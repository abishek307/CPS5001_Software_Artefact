package retail.bench;

import retail.algo.*;
import retail.ds.IndexedMaxHeap;
import retail.model.*;
import retail.service.*;
import retail.sim.DataGenerator;
import retail.sim.Simulation;

import java.io.*;
import java.util.*;
import java.util.function.*;

/**
 * Empirical evaluation. Usage: java -cp out retail.bench.Benchmark e1 e2 ... | all
 * Timing: warm-up runs (JIT) then N timed trials; reports mean, sample standard deviation and a 95%
 * confidence interval (Student t). Setup work is excluded from the timed region. Results go to results/*.csv.
 */
public final class Benchmark {
    static volatile long SINK;
    static final Map<Integer, Double> T95 = Map.of(2, 4.303, 3, 3.182, 4, 2.776, 5, 2.571, 6, 2.447, 7, 2.365, 8, 2.306, 9, 2.262, 14, 2.145, 19, 2.093);
    static PrintWriter out;
    static int minWarm = 6;

    record Stat(double mean, double sd, double ci95) { }
    interface Prep { Runnable prepare(); }

    static Stat time(int warmup, int trials, Prep p) {
        double[] ms = new double[trials];
        warmup = Math.max(warmup, minWarm);
        for (int i = 0; i < warmup + trials; i++) {
            Runnable r = p.prepare();
            long t0 = System.nanoTime();
            r.run();
            double e = (System.nanoTime() - t0) / 1e6;
            if (i >= warmup) ms[i - warmup] = e;
        }
        return stat(ms);
    }
    static Stat stat(double[] x) {
        double m = 0; for (double v : x) m += v; m /= x.length;
        double var = 0; for (double v : x) var += (v - m) * (v - m);
        double sd = x.length > 1 ? Math.sqrt(var / (x.length - 1)) : 0;
        double t = T95.getOrDefault(x.length - 1, 1.96);
        return new Stat(m, sd, t * sd / Math.sqrt(x.length));
    }
    static void row(String exp, String variant, long size, String unit, Stat s, int trials) {
        out.printf(Locale.ROOT, "%s,%s,%d,%s,%.6f,%.6f,%.6f,%d%n", exp, variant, size, unit, s.mean, s.sd, s.ci95, trials);
        out.flush();
        System.out.printf(Locale.ROOT, "  %-4s %-22s n=%-8d %12.4f %s (±%.4f)%n", exp, variant, size, s.mean, unit, s.ci95);
    }

    public static void main(String[] args) throws Exception {
        new File("results").mkdirs();
        List<String> which = new ArrayList<>(Arrays.asList(args));
        if (which.isEmpty() || which.contains("all")) which = List.of("e1", "e2", "e3", "e4", "e5", "e6", "e7", "e8", "sim");
        for (String w : which) {
            try (PrintWriter pw = new PrintWriter(new FileWriter("results/" + w + ".csv"))) {
                out = pw;
                pw.println("experiment,variant,size,unit,mean,sd,ci95,trials");
                System.out.println("== " + w);
                minWarm = (w.equals("e1") || w.equals("e2") || w.equals("e3") || w.equals("e7")) ? 6 : (w.equals("e6") || w.equals("e8")) ? 4 : w.equals("e5") ? 3 : 1;
                switch (w) {
                    case "e1" -> e1Lookup();
                    case "e2" -> e2Sorting();
                    case "e3" -> e3PriorityQueues();
                    case "e4" -> e4Allocation();
                    case "e5" -> e5Scalability();
                    case "e6" -> e6Dynamic();
                    case "e7" -> e7LowStock();
                    case "e8" -> e8Demand();
                    case "sim" -> simulation();
                    default -> System.out.println("unknown experiment " + w);
                }
            }
        }
    }

    // ===================================================================== E1: product lookup
    static void e1Lookup() {
        for (int n : new int[]{1_000, 10_000, 100_000, 1_000_000}) {
            String[] sorted = new String[n];
            HashMap<String, Integer> map = new HashMap<>(n * 2);
            ArrayList<String> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) { sorted[i] = String.format("P%07d", i); map.put(sorted[i], i); list.add(sorted[i]); }
            Random rnd = new Random(1);
            int q = 200_000, ql = n >= 100_000 ? 50 : n >= 10_000 ? 500 : 5_000;
            String[] keys = new String[q];
            for (int i = 0; i < q; i++) keys[i] = sorted[rnd.nextInt(n)];
            Stat h = time(3, 10, () -> () -> { long s = 0; for (String k : keys) s += map.get(k); SINK = s; });
            Stat b = time(3, 10, () -> () -> { long s = 0; for (String k : keys) s += Searching.binarySearch(sorted, k); SINK = s; });
            Stat l = time(2, 7, () -> () -> { long s = 0; for (int i = 0; i < ql; i++) { String k = keys[i]; s += Searching.linearSearch(list, x -> x.equals(k)); } SINK = s; });
            row("e1", "hashmap", n, "ns/lookup", scale(h, 1e6 / q), 10);
            row("e1", "binary_search", n, "ns/lookup", scale(b, 1e6 / q), 10);
            row("e1", "linear_scan", n, "ns/lookup", scale(l, 1e6 / ql), 7);
        }
    }
    static Stat scale(Stat s, double f) { return new Stat(s.mean * f, s.sd * f, s.ci95 * f); }

    // ===================================================================== E2: sorting
    static void e2Sorting() {
        Comparator<Double> cmp = Comparator.naturalOrder();
        for (int n : new int[]{1_000, 10_000, 100_000, 1_000_000}) {
            Double[] master = new Double[n];
            Random rnd = new Random(2);
            for (int i = 0; i < n; i++) master[i] = rnd.nextDouble();
            int trials = n >= 1_000_000 ? 5 : 10;
            sortRow("random", n, trials, master, cmp);
        }
        int n = 100_000;
        Double[] nearly = new Double[n];
        for (int i = 0; i < n; i++) nearly[i] = (double) i;
        Random rnd = new Random(3);
        for (int i = 0; i < n / 100; i++) { int a = rnd.nextInt(n), b = rnd.nextInt(n); Double t = nearly[a]; nearly[a] = nearly[b]; nearly[b] = t; }
        sortRow("nearly_sorted", n, 10, nearly, cmp);
    }
    static void sortRow(String kind, int n, int trials, Double[] master, Comparator<Double> cmp) {
        int reps = Math.max(1, 200_000 / n);                 // batch tiny sorts so each trial is long enough to time
        row("e2", "merge_sort_" + kind, n, "ms", scale(time(3, trials, () -> { Double[][] a = clones(master, reps); return () -> { for (Double[] x : a) Sorting.mergeSort(x, cmp); SINK = a.length; }; }), 1.0 / reps), trials);
        row("e2", "quick_sort_" + kind, n, "ms", scale(time(3, trials, () -> { Double[][] a = clones(master, reps); return () -> { for (Double[] x : a) Sorting.quickSort(x, cmp); SINK = a.length; }; }), 1.0 / reps), trials);
        row("e2", "java_timsort_" + kind, n, "ms", scale(time(3, trials, () -> { Double[][] a = clones(master, reps); return () -> { for (Double[] x : a) Arrays.sort(x, cmp); SINK = a.length; }; }), 1.0 / reps), trials);
        if (n <= 20_000 || kind.equals("nearly_sorted")) {
            int r2 = Math.max(1, 20_000 / n);
            row("e2", "insertion_sort_" + kind, n, "ms", scale(time(2, 7, () -> { Double[][] a = clones(master, r2); return () -> { for (Double[] x : a) Sorting.insertionSort(x, cmp); SINK = a.length; }; }), 1.0 / r2), 7);
        }
    }
    static Double[][] clones(Double[] m, int reps) { Double[][] a = new Double[reps][]; for (int i = 0; i < reps; i++) a[i] = m.clone(); return a; }

    // ===================================================================== E3: priority queue structures
    interface PQ { void insert(int k, double p); void update(int k, double p); void remove(int k); int poll(); }
    static final class HeapPQ implements PQ {
        final IndexedMaxHeap<Integer> h = new IndexedMaxHeap<>();
        public void insert(int k, double p) { h.insert(k, p); }
        public void update(int k, double p) { h.update(k, p); }
        public void remove(int k) { h.remove(k); }
        public int poll() { return h.poll(); }
    }
    /** Sorted array (ascending by priority): O(log n) search + O(n) shift on insert/update/remove, O(1) poll. */
    static final class SortedListPQ implements PQ {
        final ArrayList<double[]> a = new ArrayList<>();      // {priority, key}
        final HashMap<Integer, Double> pri = new HashMap<>();
        int find(int k, double p) {
            int lo = 0, hi = a.size();
            while (lo < hi) { int mid = (lo + hi) >>> 1; double[] e = a.get(mid); if (e[0] < p || (e[0] == p && e[1] < k)) lo = mid + 1; else hi = mid; }
            return lo;
        }
        public void insert(int k, double p) { a.add(find(k, p), new double[]{p, k}); pri.put(k, p); }
        public void remove(int k) { Double p = pri.remove(k); if (p != null) a.remove(find(k, p)); }
        public void update(int k, double p) { remove(k); insert(k, p); }
        public int poll() { double[] e = a.remove(a.size() - 1); pri.remove((int) e[1]); return (int) e[1]; }
    }
    /** Unsorted array with position index: O(1) insert/update/remove, O(n) poll (linear max scan). */
    static final class UnsortedPQ implements PQ {
        final double[] pri; final int[] pos; final int[] items; int size = 0;
        UnsortedPQ(int cap) { pri = new double[cap]; pos = new int[cap]; items = new int[cap]; Arrays.fill(pos, -1); }
        public void insert(int k, double p) { pri[k] = p; pos[k] = size; items[size++] = k; }
        public void update(int k, double p) { pri[k] = p; }
        public void remove(int k) { int i = pos[k]; if (i < 0) return; int last = items[--size]; items[i] = last; pos[last] = i; pos[k] = -1; }
        public int poll() { int best = 0; for (int i = 1; i < size; i++) if (pri[items[i]] > pri[items[best]]) best = i; int k = items[best]; remove(k); return k; }
    }
    static void e3PriorityQueues() {
        int[] sizes = {1_000, 2_000, 4_000, 8_000, 16_000, 32_000, 64_000, 256_000, 1_000_000};
        for (int n : sizes) {
            Random rnd = new Random(4);
            double[] p0 = new double[n], p1 = new double[n];
            int[] upd = new int[n / 2], rem = new int[n / 4];
            Integer[] perm = new Integer[n];
            for (int i = 0; i < n; i++) { p0[i] = rnd.nextDouble(); p1[i] = rnd.nextDouble(); perm[i] = i; }
            for (int i = 0; i < upd.length; i++) upd[i] = rnd.nextInt(n);
            Collections.shuffle(Arrays.asList(perm), rnd);
            for (int i = 0; i < rem.length; i++) rem[i] = perm[i];
            int trials = n >= 256_000 ? 5 : 7;
            Map<String, IntFunction<PQ>> impls = new LinkedHashMap<>();
            impls.put("indexed_heap", c -> new HeapPQ());
            if (n <= 64_000) { impls.put("sorted_array", c -> new SortedListPQ()); impls.put("unsorted_array", UnsortedPQ::new); }
            for (var e : impls.entrySet()) {
                int reps = Math.max(1, 16_000 / n);
                Stat s = scale(time(2, trials, () -> { PQ[] qs = new PQ[reps]; for (int i = 0; i < reps; i++) qs[i] = e.getValue().apply(n); return () -> {
                    for (PQ q : qs) {
                        for (int i = 0; i < n; i++) q.insert(i, p0[i]);
                        for (int k : upd) q.update(k, p1[k]);
                        for (int k : rem) q.remove(k);
                        long s2 = 0; int live = n - rem.length;
                        for (int i = 0; i < live; i++) s2 += q.poll();
                        SINK = s2;
                    } }; }), 1.0 / reps);
                row("e3", e.getKey(), n, "ms", s, trials);
            }
        }
    }

    // ===================================================================== E4: allocation algorithms
    static AllocationStrategy[] strategies() {
        return new AllocationStrategy[]{new FcfsStrategy(), new PriorityGreedyStrategy(), new ValueDensityStrategy(), new WeightedFairShareStrategy()};
    }
    static void e4Allocation() throws IOException {
        // (a) quality vs scarcity: 50 requests, 500 random instances per scarcity level
        try (PrintWriter q = new PrintWriter(new FileWriter("results/e4_quality.csv"))) {
            q.println("scarcity,strategy,fill_rate,weighted_fill,weighted_fill_ci95,jain,unserved,urgent_fulfilled");
            for (double sc : new double[]{0.2, 0.4, 0.6, 0.8, 1.0}) {
                Map<String, double[][]> acc = new LinkedHashMap<>();
                for (AllocationStrategy s : strategies()) acc.put(s.name(), new double[5][500]);
                Random rnd = new Random(5);
                for (int t = 0; t < 500; t++) {
                    int n = 50; int[] need = new int[n]; double[] w = new double[n]; long[] c = new long[n]; int total = 0;
                    for (int i = 0; i < n; i++) { need[i] = 20 + rnd.nextInt(181); w[i] = 0.05 + 0.95 * rnd.nextDouble(); c[i] = rnd.nextInt(10_000); total += need[i]; }
                    int supply = (int) Math.round(sc * total);
                    for (AllocationStrategy s : strategies()) {
                        AllocationMetrics m = AllocationMetrics.of(s.allocate(supply, need, w, c), need, w);
                        double[][] a = acc.get(s.name());
                        a[0][t] = m.fillRate(); a[1][t] = m.weightedFill(); a[2][t] = m.jain(); a[3][t] = m.unserved(); a[4][t] = m.urgentFulfilled();
                    }
                }
                for (var e : acc.entrySet()) {
                    double[][] a = e.getValue();
                    Stat wf = stat(a[1]);
                    q.printf(Locale.ROOT, "%.1f,%s,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f%n", sc, e.getKey(), stat(a[0]).mean, wf.mean, 1.96 * wf.sd / Math.sqrt(500), stat(a[2]).mean, stat(a[3]).mean, stat(a[4]).mean);
                    System.out.printf(Locale.ROOT, "  scarcity %.1f %-18s fill=%.3f weighted=%.3f jain=%.3f unserved=%.3f urgent=%.3f%n", sc, e.getKey(), stat(a[0]).mean, wf.mean, stat(a[2]).mean, stat(a[3]).mean, stat(a[4]).mean);
                }
            }
        }
        // (b) runtime vs number of competing requests
        for (int n : new int[]{100, 1_000, 10_000, 100_000, 1_000_000}) {
            Random rnd = new Random(6);
            int[] need = new int[n]; double[] w = new double[n]; long[] c = new long[n]; long total = 0;
            for (int i = 0; i < n; i++) { need[i] = 20 + rnd.nextInt(181); w[i] = 0.05 + 0.95 * rnd.nextDouble(); c[i] = rnd.nextInt(1_000_000); total += need[i]; }
            int supply = (int) (total / 2);
            int trials = n >= 1_000_000 ? 5 : 10;
            int reps = Math.max(1, 20_000 / n);
            for (AllocationStrategy s : strategies())
                row("e4", s.name(), n, "ms", scale(time(3, trials, () -> () -> { for (int rp = 0; rp < reps; rp++) SINK = s.allocate(supply, need, w, c)[0]; }), 1.0 / reps), trials);
        }
    }

    // ===================================================================== E5: end-to-end scalability
    static void e5Scalability() {
        for (int s : new int[]{1, 2, 4, 8, 16}) {
            int stores = 25 * s, products = 250 * s, reqs = 2500 * s;
            int trials = 5;
            long[] sizeHolder = {reqs};
            row("e5", "build_network", reqs, "ms", time(1, trials, () -> () -> { SINK = DataGenerator.buildNetwork(5, stores, products, 8, 9).inventory.productCount(); }), trials);
            row("e5", "submit_requests", reqs, "ms", time(1, trials, () -> { SupermarketSystem sys = DataGenerator.buildNetwork(5, stores, products, 8, 9);
                return () -> SINK = DataGenerator.submitRandomRequests(sys, reqs, 10); }), trials);
            row("e5", "allocate_batch_fairshare", reqs, "ms", time(1, trials, () -> { SupermarketSystem sys = DataGenerator.buildNetwork(5, stores, products, 8, 9);
                DataGenerator.submitRandomRequests(sys, reqs, 10);
                return () -> SINK = sys.engine.allocateAll(new WeightedFairShareStrategy(), sys.now()); }), trials);
            row("e5", "process_online_priority", reqs, "ms", time(1, trials, () -> { SupermarketSystem sys = DataGenerator.buildNetwork(5, stores, products, 8, 9);
                DataGenerator.submitRandomRequests(sys, reqs, 10);
                return () -> SINK = sys.engine.processInPriorityOrder(sys.now()); }), trials);
            System.out.println("   (scale " + s + ": " + stores + " stores, " + products + " products, " + sizeHolder[0] + " requests)");
        }
    }

    // ===================================================================== E6: incremental vs full recomputation
    static SupermarketSystem loadedSystem(int r) {
        SupermarketSystem sys = DataGenerator.buildNetwork(5, 400, 1000, 8, 11);
        DataGenerator.submitRandomRequests(sys, r, 12);
        for (DistributionCentre dc : sys.inventory.distributionCentres())          // empty DCs: all requests are backorders
            for (String c : new ArrayList<>(dc.trackedProducts())) dc.setStock(c, 0);
        return sys;
    }
    static void e6Dynamic() {
        for (int r : new int[]{5_000, 10_000, 20_000, 40_000, 80_000}) {
            SupermarketSystem sys = loadedSystem(r);
            int made = sys.requests.openCount();
            List<String> codes = new ArrayList<>(sys.requests.productsWithOpenRequests());
            Collections.sort(codes);
            Random rnd = new Random(13);
            int events = 200;
            // (1) demand surge on one product: re-score that product's requests vs re-score everything
            row("e6", "surge_incremental", made, "us/event", scale(time(2, 7, () -> () -> { for (int i = 0; i < events; i++) SINK = sys.requests.reprioritiseProduct(codes.get(rnd.nextInt(codes.size())), 1.0, sys.now()); }), 1000.0 / events), 7);
            row("e6", "surge_full_refresh", made, "us/event", scale(time(1, 7, () -> () -> { for (int i = 0; i < 20; i++) sys.requests.refreshAll(sys.now()); }), 1000.0 / 20), 7);

            // (2) cancellation: each trial cancels distinct, still-open requests
            List<String> ids = new ArrayList<>();
            for (ReplenishmentRequest q : sys.requests.openRequests()) ids.add(q.getId());
            Collections.sort(ids); Collections.shuffle(ids, new Random(14));
            int cev = 50, total = (6 + 7) * cev;
            if (total > ids.size()) throw new IllegalStateException("not enough requests");
            int[] cursor = {0};
            row("e6", "cancel_indexed_heap", made, "us/event", scale(time(2, 7, () -> () -> { for (int i = 0; i < cev; i++) SINK = sys.requests.cancel(ids.get(cursor[0]++)) ? 1 : 0; }), 1000.0 / cev), 7);
            List<String> plain = new ArrayList<>(ids);
            int[] cursor2 = {0};
            row("e6", "cancel_plain_list", made, "us/event", scale(time(2, 7, () -> () -> { for (int i = 0; i < cev; i++) { int ix = plain.indexOf(ids.get(cursor2[0]++)); plain.remove(ix); SINK = ix; } }), 1000.0 / cev), 7);

            // (3) delivery: re-allocate only the delivered product (index) vs find its requests by scanning all open requests
            int dev = 100;
            row("e6", "delivery_product_index", made, "us/event", scale(time(1, 7, () -> { SupermarketSystem s2 = loadedSystem(r); List<String> c2 = new ArrayList<>(s2.requests.productsWithOpenRequests()); Collections.sort(c2); Random g = new Random(15);
                return () -> { for (int i = 0; i < dev; i++) { String c = c2.get(g.nextInt(c2.size())); s2.inventory.receiveDelivery("DC01", c, 50); SINK = s2.engine.allocateProduct(c, s2.strategy(), s2.now()); } }; }), 1000.0 / dev), 7);
            row("e6", "delivery_scan_all_requests", made, "us/event", scale(time(1, 7, () -> { SupermarketSystem s2 = loadedSystem(r); List<String> c2 = new ArrayList<>(s2.requests.productsWithOpenRequests()); Collections.sort(c2); Random g = new Random(15);
                return () -> { for (int i = 0; i < dev; i++) { String c = c2.get(g.nextInt(c2.size())); s2.inventory.receiveDelivery("DC01", c, 50);
                    int k = 0; for (ReplenishmentRequest q : s2.requests.openRequests()) if (q.getProductCode().equals(c)) k++;       // no per-product index
                    SINK = k + s2.engine.allocateProduct(c, s2.strategy(), s2.now()); } }; }), 1000.0 / dev), 7);
        }
    }

    // ===================================================================== E7: low-stock query
    static void e7LowStock() {
        for (int n : new int[]{1_000, 10_000, 100_000, 1_000_000}) {
            Store st = new Store("S", "S", 0, 0, 30, 120);
            Random rnd = new Random(14);
            for (int i = 0; i < n; i++) st.setStock("P" + i, rnd.nextInt(100_000));
            int thr = 100;                                   // ~0.1% of products qualify
            int queries = 200;
            row("e7", "treemap_index", n, "us/query", scale(time(3, 10, () -> () -> { long s = 0; for (int i = 0; i < queries; i++) s += st.productsBelow(thr).size(); SINK = s; }), 1000.0 / queries), 10);
            row("e7", "full_scan", n, "us/query", scale(time(2, 7, () -> () -> { long s = 0; for (int i = 0; i < 20; i++) { int c = 0; for (String code : st.trackedProducts()) if (st.getStock(code) < thr) c++; s += c; } SINK = s; }), 1000.0 / 20), 7);
        }
    }

    // ===================================================================== E8: demand analysis scalability
    static void e8Demand() {
        SupermarketSystem net = DataGenerator.buildNetwork(3, 200, 2000, 8, 15);
        for (int pairs : new int[]{20, 40, 80, 160, 320}) {
            final List<SaleRecord> sales = DataGenerator.generateSales(net, 120, pairs, 16);
            int n = sales.size();
            row("e8", "ingest", n, "ms", time(1, 5, () -> { DemandAnalyser d = new DemandAnalyser(); return () -> { d.recordAll(sales); SINK = d.days(); }; }), 5);
            DemandAnalyser d = new DemandAnalyser(); d.recordAll(sales);
            row("e8", "top10_products", n, "ms", time(2, 7, () -> () -> SINK = d.topProducts(10).size()), 7);
            row("e8", "rank_all_products", n, "ms", time(2, 7, () -> () -> SINK = d.rankAllProducts().size()), 7);
            row("e8", "consistent_stores", n, "ms", time(2, 7, () -> () -> SINK = d.consistentlyHighDemandStores(0.75).size()), 7);
            row("e8", "unusual_demand", n, "ms", time(2, 7, () -> () -> SINK = d.unusualDemand(3, 4.0).size()), 7);
            row("e8", "shortage_scan", n, "ms", time(2, 7, () -> () -> SINK = d.findShortages(net.inventory, 2.0, 14).size()), 7);
        }
    }

    // ===================================================================== SIM: closed-loop workload
    static void simulation() throws IOException {
        int seeds = 10;
        try (PrintWriter q = new PrintWriter(new FileWriter("results/sim_quality.csv")); PrintWriter sdw = new PrintWriter(new FileWriter("results/sim_seeds.csv"))) {
            q.println("scarcity,config,lost_sales_pct,lost_ci95,stockout_pct,late_pct,runtime_ms");
            sdw.println("scarcity,config,seed,lost_pct,stockout_pct,late_pct");
            for (double sc : new double[]{0.5, 0.6, 0.7, 0.8, 0.9}) {
                for (String cfg : new String[]{"FCFS", "PriorityGreedy", "ValueDensity", "WeightedFairShare", "WeightedFairShare_noForecast"}) {
                    double[] lost = new double[seeds], so = new double[seeds], late = new double[seeds], rt = new double[seeds];
                    for (int sd = 0; sd < seeds; sd++) {
                        AllocationStrategy s = switch (cfg) {
                            case "FCFS" -> new FcfsStrategy();
                            case "PriorityGreedy" -> new PriorityGreedyStrategy();
                            case "ValueDensity" -> new ValueDensityStrategy();
                            default -> new WeightedFairShareStrategy();
                        };
                        Simulation.Result r = Simulation.run(s, !cfg.endsWith("noForecast"), sc, 40, 150, 30, 60, 100 + sd);
                        lost[sd] = r.lostSalesRate() * 100; so[sd] = r.stockoutRate() * 100; late[sd] = r.lateShare() * 100; rt[sd] = r.runtimeMs();
                        sdw.printf(Locale.ROOT, "%.1f,%s,%d,%.5f,%.5f,%.5f%n", sc, cfg, sd, lost[sd], so[sd], late[sd]);
                    }
                    Stat l = stat(lost);
                    q.printf(Locale.ROOT, "%.1f,%s,%.4f,%.4f,%.4f,%.4f,%.1f%n", sc, cfg, l.mean, l.ci95, stat(so).mean, stat(late).mean, stat(rt).mean);
                    q.flush();
                    System.out.printf(Locale.ROOT, "  scarcity %.1f %-30s lost=%.3f%% (±%.3f) stockout=%.3f%% late=%.1f%% %.0f ms%n", sc, cfg, l.mean, l.ci95, stat(so).mean, stat(late).mean, stat(rt).mean);
                }
            }
        }
        // large workload: runtime of one full simulation vs network size
        for (int[] cfg : new int[][]{{40, 150, 30}, {80, 300, 40}, {160, 600, 50}, {320, 1200, 60}}) {
            int stores = cfg[0], products = cfg[1], pairs = cfg[2];
            double[] rt = new double[3];
            for (int i = 0; i < 3; i++) rt[i] = Simulation.run(new WeightedFairShareStrategy(), true, 0.8, stores, products, pairs, 60, 500 + i).runtimeMs();
            row("sim", "fairshare_60_days", (long) stores * pairs * 60, "ms", stat(rt), 3);
        }
    }
}
