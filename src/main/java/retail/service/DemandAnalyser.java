package retail.service;

import retail.algo.Sorting;
import retail.algo.TopK;
import retail.model.SaleRecord;
import retail.model.Store;

import java.util.*;

/**
 * Demand analysis over historical / simulated sales using aggregation, ranking, frequency analysis,
 * z-score anomaly detection, lag-7 autocorrelation (periodicity) and least-squares trend fitting.
 * No machine learning is used.
 * <p>Ingestion is streaming: record() is O(1) amortised, and keeps daily series per product, per store
 * and per (store, product) pair in growable long[] arrays indexed by day.
 */
public class DemandAnalyser {
    public record Ranked(String id, double value) { }
    public record Seasonality(boolean periodic, int peakWeekday, double peakIndex, double lag7Autocorrelation) { }
    public record DemandAlert(String productCode, double recentMean, double baselineMean, double zScore) { }
    public record Trend(String productCode, double relativeSlopePerDay, String label) { }
    public record ShortageAlert(String storeId, String productCode, int stock, double dailyDemand,
                                double coverDays, String severity) { }

    private final HashMap<String, long[]> productDaily = new HashMap<>();
    private final HashMap<String, long[]> storeDaily = new HashMap<>();
    private final HashMap<String, long[]> pairDaily = new HashMap<>();
    private final HashMap<String, Long> productTotal = new HashMap<>();
    private int maxDay = -1;

    // ------------------------------------------------------------ ingestion
    public void record(SaleRecord s) {
        add(productDaily, s.productCode(), s.day(), s.quantity());
        add(storeDaily, s.storeId(), s.day(), s.quantity());
        add(pairDaily, s.storeId() + "|" + s.productCode(), s.day(), s.quantity());
        productTotal.merge(s.productCode(), (long) s.quantity(), Long::sum);
        if (s.day() > maxDay) maxDay = s.day();
    }
    public void recordAll(Collection<SaleRecord> sales) { for (SaleRecord s : sales) record(s); }

    private static void add(HashMap<String, long[]> m, String key, int day, int qty) {
        long[] a = m.get(key);
        if (a == null) { a = new long[Math.max(32, day + 1)]; m.put(key, a); }
        else if (day >= a.length) { a = Arrays.copyOf(a, Math.max(a.length * 2, day + 1)); m.put(key, a); }
        a[day] += qty;
    }
    public int days() { return maxDay + 1; }

    private double[] series(HashMap<String, long[]> m, String key) {
        double[] out = new double[days()];
        long[] a = m.get(key);
        if (a != null) for (int i = 0; i < out.length && i < a.length; i++) out[i] = a[i];
        return out;
    }

    // ------------------------------------------------------------ rates used by the allocator
    /** Mean daily units sold at a store for a product over the last windowDays. O(window). */
    public double dailyDemand(String storeId, String code, int windowDays) {
        long[] a = pairDaily.get(storeId + "|" + code);
        if (a == null) return 0;
        int end = days(), start = Math.max(0, end - windowDays);
        long sum = 0;
        for (int d = start; d < end && d < a.length; d++) sum += a[d];
        return (double) sum / Math.max(1, end - start);
    }
    public double historicalDailyDemand(String code) {
        Long t = productTotal.get(code);
        return t == null || days() == 0 ? 0 : (double) t / days();
    }

    // ------------------------------------------------------------ ranking
    /** Highest-demand products (top-k by total units). O(P log k). */
    public List<Ranked> topProducts(int k) {
        return TopK.largest(rankedTotals(), k, Comparator.comparingDouble(Ranked::value));
    }
    /** Lowest-demand products among those with recorded sales. */
    public List<Ranked> bottomProducts(int k) {
        return TopK.smallest(rankedTotals(), k, Comparator.comparingDouble(Ranked::value));
    }
    /** Full ranking of all products by demand using our own merge sort. O(P log P). */
    public List<Ranked> rankAllProducts() {
        List<Ranked> all = rankedTotals();
        return Sorting.sorted(all, (a, b) -> Double.compare(b.value(), a.value()));
    }
    private List<Ranked> rankedTotals() {
        List<Ranked> out = new ArrayList<>(productTotal.size());
        for (Map.Entry<String, Long> e : productTotal.entrySet()) out.add(new Ranked(e.getKey(), e.getValue()));
        return out;
    }

    /** Stores whose weekly volume is in the top quartile in at least {@code fraction} of the weeks.
     *  Frequency analysis on per-week ranks. O(W * S log S). */
    public List<Ranked> consistentlyHighDemandStores(double fraction) {
        int weeks = days() / 7;
        if (weeks == 0) return List.of();
        List<String> ids = new ArrayList<>(storeDaily.keySet());
        int[] hits = new int[ids.size()];
        for (int w = 0; w < weeks; w++) {
            Double[] vol = new Double[ids.size()];
            Integer[] order = new Integer[ids.size()];
            for (int i = 0; i < vol.length; i++) {
                long[] a = storeDaily.get(ids.get(i));
                double sum = 0;
                for (int d = w * 7; d < w * 7 + 7 && d < a.length; d++) sum += a[d];
                vol[i] = sum; order[i] = i;
            }
            Sorting.mergeSort(order, (x, y) -> Double.compare(vol[y], vol[x]));
            int top = Math.max(1, ids.size() / 4);
            for (int r = 0; r < top; r++) hits[order[r]]++;
        }
        List<Ranked> out = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            double f = (double) hits[i] / weeks;
            if (f >= fraction) out.add(new Ranked(ids.get(i), f));
        }
        return Sorting.sorted(out, (a, b) -> Double.compare(b.value(), a.value()));
    }

    // ------------------------------------------------------------ patterns
    /** Weekly seasonality: mean per weekday relative to overall mean, plus lag-7 autocorrelation. */
    public Seasonality seasonality(String code) {
        double[] x = series(productDaily, code);
        int n = x.length;
        if (n < 21) return new Seasonality(false, -1, 1.0, 0);
        double[] sum = new double[7]; int[] cnt = new int[7];
        double mean = 0;
        for (int d = 0; d < n; d++) { sum[d % 7] += x[d]; cnt[d % 7]++; mean += x[d]; }
        mean /= n;
        if (mean == 0) return new Seasonality(false, -1, 1.0, 0);
        int peak = 0; double peakIdx = 0;
        for (int w = 0; w < 7; w++) {
            double idx = (sum[w] / cnt[w]) / mean;
            if (idx > peakIdx) { peakIdx = idx; peak = w; }
        }
        double num = 0, den = 0;
        for (int d = 0; d < n; d++) { den += (x[d] - mean) * (x[d] - mean); if (d + 7 < n) num += (x[d] - mean) * (x[d + 7] - mean); }
        double r7 = den == 0 ? 0 : num / den;
        return new Seasonality(r7 > 0.4 && peakIdx > 1.15, peak, peakIdx, r7);
    }

    /** Products whose last {@code recent} days are significantly above the earlier baseline (z-score). */
    public List<DemandAlert> unusualDemand(int recent, double zThreshold) {
        List<DemandAlert> out = new ArrayList<>();
        int n = days();
        if (n < recent + 14) return out;
        for (String code : productDaily.keySet()) {
            double[] x = series(productDaily, code);
            int m = n - recent;
            double mu = 0;
            for (int d = 0; d < m; d++) mu += x[d];
            mu /= m;
            double var = 0;
            for (int d = 0; d < m; d++) var += (x[d] - mu) * (x[d] - mu);
            double sd = Math.max(Math.sqrt(var / m), Math.sqrt(Math.max(mu, 1.0)));   // Poisson floor
            double rm = 0;
            for (int d = m; d < n; d++) rm += x[d];
            rm /= recent;
            double z = (rm - mu) / (sd / Math.sqrt(recent));
            if (z >= zThreshold && rm >= 1.5 * mu) out.add(new DemandAlert(code, rm, mu, z));
        }
        return Sorting.sorted(out, (a, b) -> Double.compare(b.zScore(), a.zScore()));
    }

    /** Least-squares slope over the last window days, relative to the mean (fraction per day). */
    public Trend trend(String code, int window) {
        double[] x = series(productDaily, code);
        int n = x.length, w = Math.min(window, n);
        if (w < 3) return new Trend(code, 0, "stable");
        double sx = 0, sy = 0, sxy = 0, sxx = 0;
        for (int i = 0; i < w; i++) { double xi = i, yi = x[n - w + i]; sx += xi; sy += yi; sxy += xi * yi; sxx += xi * xi; }
        double denom = w * sxx - sx * sx;
        double slope = denom == 0 ? 0 : (w * sxy - sx * sy) / denom;
        double mean = sy / w;
        double rel = mean == 0 ? 0 : slope / mean;
        return new Trend(code, rel, rel > 0.015 ? "rising" : rel < -0.015 ? "falling" : "stable");
    }

    /** Products with a rising trend, steepest first. O(P * window). */
    public List<Trend> risingProducts(int window, int k) {
        List<Trend> all = new ArrayList<>();
        for (String code : productDaily.keySet()) { Trend t = trend(code, window); if (t.label().equals("rising")) all.add(t); }
        return TopK.largest(all, k, Comparator.comparingDouble(Trend::relativeSlopePerDay));
    }

    // ------------------------------------------------------------ shortages
    /**
     * Emerging stock shortages: store/product pairs whose days of cover (stock / recent daily demand)
     * fall below the threshold. Only pairs with sales history are examined, so the cost is
     * O(#pairs with demand), not O(stores x products).
     */
    public List<ShortageAlert> findShortages(InventoryService inv, double coverThresholdDays, int window) {
        List<ShortageAlert> out = new ArrayList<>();
        for (Map.Entry<String, long[]> e : pairDaily.entrySet()) {
            String key = e.getKey();
            int bar = key.indexOf('|');
            String storeId = key.substring(0, bar), code = key.substring(bar + 1);
            Store s = inv.getStore(storeId);
            if (s == null || inv.getProduct(code) == null) continue;
            double rate = dailyDemand(storeId, code, window);
            if (rate <= 0) continue;
            int stock = s.getStock(code);
            double cover = stock / rate;
            if (cover < coverThresholdDays)
                out.add(new ShortageAlert(storeId, code, stock, rate, cover,
                        stock == 0 ? "STOCKOUT" : cover < 1 ? "CRITICAL" : "WARNING"));
        }
        return Sorting.sorted(out, (a, b) -> a.coverDays() != b.coverDays()
                ? Double.compare(a.coverDays(), b.coverDays()) : Double.compare(b.dailyDemand(), a.dailyDemand()));
    }
}
