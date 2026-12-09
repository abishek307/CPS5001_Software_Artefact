package retail.test;

import retail.algo.*;
import retail.ds.IndexedMaxHeap;
import retail.ds.Trie;
import retail.model.*;
import retail.service.*;
import retail.sim.DataGenerator;

import java.util.*;

/**
 * Dependency-free unit/property tests (JUnit-style assertions). Run: java -cp out retail.test.SelfTests
 * Each test method is independent; exit code 1 if any check fails. (The same checks port directly to JUnit 5.)
 */
public final class SelfTests {
    private static int passed = 0, failed = 0;

    public static void main(String[] args) {
        run("heap orders by priority and breaks ties FIFO", SelfTests::heapOrdering);
        run("heap update/remove/rebuild match a reference", SelfTests::heapAgainstReference);
        run("merge sort and quick sort match Arrays.sort", SelfTests::sortingMatchesReference);
        run("binary search, lowerBound and prefixRange", SelfTests::searching);
        run("top-k selection matches full sort", SelfTests::topK);
        run("trie prefix search", SelfTests::trie);
        run("allocation strategies satisfy the contract", SelfTests::strategyContract);
        run("fair share serves every request with share >= 1 unit; value density is optimal for weighted fill", SelfTests::strategyQuality);
        run("worked example: 500 units for 750 demanded", SelfTests::workedExample);
        run("inventory indexes stay consistent with brute force", SelfTests::inventoryConsistency);
        run("product removal cleans every index", SelfTests::productRemoval);
        run("request priority: urgent beats routine; cancel works; no duplicates", SelfTests::requestPriority);
        run("stock is conserved through allocation and delivery", SelfTests::stockConservation);
        run("partial fulfilment completes after a delivery", SelfTests::partialThenDelivery);
        run("dynamic events: surge, withdrawal, DC stock-out", SelfTests::dynamicEvents);
        run("demand analysis: spike, seasonality, shortage, trend", SelfTests::demandAnalysis);
        System.out.printf("%n%d passed, %d failed%n", passed, failed);
        if (failed > 0) System.exit(1);
    }

    // ------------------------------------------------------------------ harness
    private interface Test { void run() throws Exception; }
    private static void run(String name, Test t) {
        try { t.run(); passed++; System.out.println("PASS  " + name); }
        catch (Throwable e) { failed++; System.out.println("FAIL  " + name + " -> " + e); }
    }
    private static void check(boolean cond, String msg) { if (!cond) throw new AssertionError(msg); }
    private static void eq(Object a, Object b, String msg) { check(Objects.equals(a, b), msg + " expected=" + b + " actual=" + a); }

    // ------------------------------------------------------------------ data structures
    static void heapOrdering() {
        IndexedMaxHeap<String> h = new IndexedMaxHeap<>();
        h.insert("a", 1); h.insert("b", 5); h.insert("c", 5); h.insert("d", 3);
        eq(h.poll(), "b", "first of tie is oldest"); eq(h.poll(), "c", "second tie");
        eq(h.poll(), "d", "next"); eq(h.poll(), "a", "last"); check(h.poll() == null, "empty");
    }
    static void heapAgainstReference() {
        Random rnd = new Random(1);
        IndexedMaxHeap<Integer> h = new IndexedMaxHeap<>();
        Map<Integer, Double> ref = new HashMap<>();
        for (int step = 0; step < 5000; step++) {
            int k = rnd.nextInt(300), op = rnd.nextInt(4);
            if (op <= 1) { double p = rnd.nextDouble(); h.insert(k, p); ref.put(k, p); }
            else if (op == 2) { eq(h.remove(k), ref.remove(k) != null, "remove result"); }
            else if (!ref.isEmpty()) {
                double max = Collections.max(ref.values());
                Integer top = h.poll();
                eq(ref.get(top), max, "poll returns a maximum"); ref.remove(top);
            }
            if (step % 500 == 0) { h.rebuild(x -> ref.get(x) * 0 + ref.get(x)); }
            eq(h.size(), ref.size(), "size");
        }
    }
    static void sortingMatchesReference() {
        Random rnd = new Random(2);
        for (int n : new int[]{0, 1, 2, 15, 16, 17, 100, 1000, 5000}) {
            Integer[] a = new Integer[n];
            for (int i = 0; i < n; i++) a[i] = rnd.nextInt(50);
            Integer[] m = a.clone(), q = a.clone(), ref = a.clone();
            Sorting.mergeSort(m, Comparator.naturalOrder()); Sorting.quickSort(q, Comparator.naturalOrder());
            Arrays.sort(ref);
            check(Arrays.equals(m, ref), "merge sort n=" + n); check(Arrays.equals(q, ref), "quick sort n=" + n);
        }
        // stability of merge sort
        record P(int key, int id) { }
        P[] ps = new P[200];
        for (int i = 0; i < ps.length; i++) ps[i] = new P(rnd.nextInt(5), i);
        Sorting.mergeSort(ps, Comparator.comparingInt(P::key));
        for (int i = 1; i < ps.length; i++) check(ps[i - 1].key() < ps[i].key() || (ps[i - 1].key() == ps[i].key() && ps[i - 1].id() < ps[i].id()), "stable");
    }
    static void searching() {
        String[] s = {"A1", "B1", "B2", "B3", "C1"};
        eq(Searching.binarySearch(s, "B2"), 2, "found"); eq(Searching.binarySearch(s, "Z"), -1, "missing");
        eq(Searching.lowerBound(s, "B"), 1, "lower bound"); eq(Searching.prefixRange(s, "B"), List.of("B1", "B2", "B3"), "prefix");
        eq(Searching.lowerBound(new int[]{1, 3, 5, 7}, 4), 2, "int lower bound");
    }
    static void topK() {
        Random rnd = new Random(3);
        List<Integer> xs = new ArrayList<>();
        for (int i = 0; i < 1000; i++) xs.add(rnd.nextInt(10000));
        List<Integer> ref = new ArrayList<>(xs); ref.sort(Comparator.reverseOrder());
        eq(TopK.largest(xs, 10, Comparator.naturalOrder()), ref.subList(0, 10), "top 10");
        eq(TopK.largest(xs, 5000, Comparator.naturalOrder()).size(), 1000, "k > n");
    }
    static void trie() {
        Trie t = new Trie(); t.insert("Organic Milk", "P1"); t.insert("Organic Eggs", "P2"); t.insert("Oat Milk", "P3");
        eq(new HashSet<>(t.withPrefix("org")), Set.of("P1", "P2"), "prefix org"); eq(t.withPrefix("zzz").size(), 0, "none");
        t.remove("Organic Milk", "P1"); eq(t.withPrefix("organic milk").size(), 0, "removed");
    }

    // ------------------------------------------------------------------ allocation
    static void strategyContract() {
        Random rnd = new Random(4);
        List<AllocationStrategy> all = List.of(new FcfsStrategy(), new PriorityGreedyStrategy(), new ValueDensityStrategy(), new WeightedFairShareStrategy());
        for (int t = 0; t < 500; t++) {
            int n = 1 + rnd.nextInt(30);
            int[] need = new int[n]; double[] w = new double[n]; long[] c = new long[n];
            int total = 0;
            for (int i = 0; i < n; i++) { need[i] = 1 + rnd.nextInt(200); w[i] = 0.01 + rnd.nextDouble(); c[i] = rnd.nextInt(1000); total += need[i]; }
            int supply = rnd.nextInt(total + 100);
            for (AllocationStrategy s : all) {
                int[] x = s.allocate(supply, need, w, c);
                int sum = 0;
                for (int i = 0; i < n; i++) { check(x[i] >= 0 && x[i] <= need[i], s.name() + " bounds"); sum += x[i]; }
                eq(sum, Math.min(supply, total), s.name() + " is work-conserving (uses all stock when demand exceeds it)");
            }
        }
    }
    static void strategyQuality() {
        Random rnd = new Random(5);
        for (int t = 0; t < 300; t++) {
            int n = 3 + rnd.nextInt(20);
            int[] need = new int[n]; double[] w = new double[n]; long[] c = new long[n];
            int total = 0;
            for (int i = 0; i < n; i++) { need[i] = 10 + rnd.nextInt(200); w[i] = 0.05 + rnd.nextDouble(); total += need[i]; }
            int supply = n + rnd.nextInt(Math.max(1, total / 2));
            int[] fair = new WeightedFairShareStrategy().allocate(supply, need, w, c);
            double wsum = 0; for (double wi : w) wsum += wi;
            for (int i = 0; i < n; i++)      // every request whose proportional share is >= 1 unit receives >= 1 unit
                if (supply * w[i] / wsum >= 1.0) check(fair[i] >= 1, "fair share starved request " + i + " (supply " + supply + ", n " + n + ")");
            double best = AllocationMetrics.of(new ValueDensityStrategy().allocate(supply, need, w, c), need, w).weightedFill();
            for (AllocationStrategy s : List.of(new FcfsStrategy(), new PriorityGreedyStrategy(), new WeightedFairShareStrategy()))
                check(AllocationMetrics.of(s.allocate(supply, need, w, c), need, w).weightedFill() <= best + 1e-9, s.name() + " cannot beat the fractional-knapsack optimum");
        }
    }
    static void workedExample() {
        int[] need = {200, 100, 150, 180, 120}; double[] w = {0.9, 0.35, 0.6, 0.25, 0.8};
        int[] x = new WeightedFairShareStrategy().allocate(500, need, w, new long[5]);
        eq(Arrays.stream(x).sum(), 500, "all 500 units distributed");
        check(x[0] > x[1] && x[4] == 120, "high priority store served more; small high-priority fully served");
    }

    // ------------------------------------------------------------------ inventory
    static void inventoryConsistency() {
        SupermarketSystem sys = DataGenerator.buildNetwork(3, 20, 200, 4, 11);
        InventoryService inv = sys.inventory;
        Random rnd = new Random(6);
        List<Store> stores = new ArrayList<>(inv.stores());
        for (int i = 0; i < 3000; i++) {
            Store s = stores.get(rnd.nextInt(stores.size()));
            inv.setStoreStock(s.getId(), String.format("P%05d", 1 + rnd.nextInt(200)), rnd.nextInt(150));
        }
        for (Store s : stores) {
            Set<String> brute = new HashSet<>();
            for (String c : s.trackedProducts()) if (s.getStock(c) < 40) brute.add(c);
            eq(new HashSet<>(inv.productsBelowThreshold(s.getId(), 40)), brute, "below-threshold at " + s.getId());
        }
        for (int p = 1; p <= 200; p += 7) {
            String code = String.format("P%05d", p);
            Set<String> brute = new HashSet<>();
            for (Store s : stores) if (s.tracks(code) && s.getStock(code) < 25) brute.add(s.getId());
            eq(new HashSet<>(inv.storesBelowThreshold(code, 25)), brute, "stores below threshold for " + code);
            int total = 0; Set<String> holders = new HashSet<>();
            for (DistributionCentre d : inv.distributionCentres()) if (d.getStock(code) > 0) { total += d.getStock(code); holders.add(d.getId()); }
            eq(inv.totalAvailable(code), total, "dc total " + code);
            Set<String> idx = new HashSet<>(); for (DistributionCentre d : inv.dcsHolding(code)) idx.add(d.getId());
            eq(idx, holders, "dc holders " + code);
        }
        eq(inv.findByCodePrefix("P0000").size(), 9, "code prefix");
    }
    static void productRemoval() {
        SupermarketSystem sys = DataGenerator.buildNetwork(2, 5, 30, 2, 12);
        InventoryService inv = sys.inventory;
        inv.removeProduct("P00005");
        check(inv.findByCode("P00005") == null, "gone");
        eq(inv.totalAvailable("P00005"), 0, "no availability"); eq(inv.dcsHolding("P00005").size(), 0, "no dc");
        eq(inv.storesBelowThreshold("P00005", 1000).size(), 0, "no stores");
        for (Store s : inv.stores()) check(!s.tracks("P00005"), "store forgot product");
        check(inv.findByCodePrefix("P00005").isEmpty(), "sorted code cache rebuilt");
    }

    // ------------------------------------------------------------------ requests / engine
    private static SupermarketSystem tiny() {
        SupermarketSystem sys = new SupermarketSystem();
        InventoryService inv = sys.inventory;
        inv.addSupplier(new Supplier("SUP1", "S", 2));
        inv.addProduct(new Product("P1", "Milk", Category.DAIRY, inv.getSupplier("SUP1"), 1));
        inv.addDistributionCentre(new DistributionCentre("DC1", "D", 0, 0));
        for (int i = 1; i <= 3; i++) { inv.addStore(new Store("S" + i, "Store" + i, i * 10, 0, 30, 120)); inv.setStoreStock("S" + i, "P1", 5); }
        return sys;
    }
    static void requestPriority() {
        SupermarketSystem sys = tiny();
        ReplenishmentRequest routine = sys.requests.submit("S1", "P1", 100, 1, 2, 72 * 60, 0);
        ReplenishmentRequest urgent = sys.requests.submit("S2", "P1", 100, 5, 30, 4 * 60, 0);
        check(sys.requests.submit("S1", "P1", 10, 3, 1, 100, 0) == null, "duplicate rejected");
        eq(sys.requests.peekTop().getId(), urgent.getId(), "urgent first");
        check(sys.requests.cancel(urgent.getId()), "cancel"); eq(sys.requests.peekTop().getId(), routine.getId(), "after cancel");
        eq(sys.requests.outstandingUnits("S2"), 0, "outstanding released");
        check(!sys.requests.cancel(urgent.getId()), "cannot cancel twice");
    }
    static long totalUnits(SupermarketSystem sys, String code) {
        long t = 0;
        for (DistributionCentre d : sys.inventory.distributionCentres()) t += d.getStock(code);
        for (Store s : sys.inventory.stores()) t += s.getStock(code);
        for (Shipment sh : sys.engine.snapshotInTransit()) if (sh.productCode().equals(code)) t += sh.quantity();
        return t;
    }
    static void stockConservation() {
        SupermarketSystem sys = DataGenerator.buildNetwork(3, 15, 40, 3, 21);
        DataGenerator.submitRandomRequests(sys, 200, 22);
        long before = 0; for (Product p : sys.inventory.allProducts()) before += totalUnits(sys, p.getCode());
        sys.engine.allocateAll(new WeightedFairShareStrategy(), sys.now());
        long mid = 0; for (Product p : sys.inventory.allProducts()) mid += totalUnits(sys, p.getCode());
        eq(mid, before, "conserved while shipments are in transit");
        sys.advanceTime(5 * 24 * 60);
        long after = 0; for (Product p : sys.inventory.allProducts()) after += totalUnits(sys, p.getCode());
        eq(after, before, "conserved after delivery"); eq(sys.engine.inTransitCount(), 0, "all delivered");
    }
    static void partialThenDelivery() {
        SupermarketSystem sys = tiny();
        sys.inventory.setDcStock("DC1", "P1", 100);
        ReplenishmentRequest a = sys.requests.submit("S1", "P1", 100, 3, 10, 48 * 60, 0);
        ReplenishmentRequest b = sys.requests.submit("S2", "P1", 100, 3, 10, 48 * 60, 0);
        sys.engine.allocateProduct("P1", new WeightedFairShareStrategy(), 0);
        eq(a.getStatus(), RequestStatus.PARTIAL, "a partial"); eq(b.getStatus(), RequestStatus.PARTIAL, "b partial");
        eq(a.getAllocated() + b.getAllocated(), 100, "all supply used");
        eq(sys.onDelivery("DC1", "P1", 500), 100, "delivery completes both");
        eq(a.getStatus(), RequestStatus.FULFILLED, "a done"); eq(b.getStatus(), RequestStatus.FULFILLED, "b done");
        eq(sys.requests.openCount(), 0, "queue empty");
    }
    static void dynamicEvents() {
        SupermarketSystem sys = tiny();
        sys.inventory.setDcStock("DC1", "P1", 1000);
        ReplenishmentRequest r = sys.requests.submit("S1", "P1", 50, 2, 4, 48 * 60, 0);
        double before = r.getScore();
        eq(sys.onDemandSurge("P1", 5.0), 1, "only that product re-scored"); check(r.getScore() > before, "surge raises score");
        sys.onProductUnavailable("P1");
        eq(sys.engine.allocateProduct("P1", new PriorityGreedyStrategy(), 0), 0, "withdrawn product is not allocated");
        eq(sys.onProductAvailableAgain("P1"), 50, "allocated once available again");
        eq(sys.inventory.dcsHolding("P1").size(), 1, "one DC");
        check(!sys.onDcStockout("DC1", "P1"), "no stock elsewhere"); eq(sys.inventory.dcsHolding("P1").size(), 0, "index updated");
    }

    // ------------------------------------------------------------------ demand analysis
    static void demandAnalysis() {
        SupermarketSystem sys = tiny();
        DemandAnalyser d = sys.demand;
        Random rnd = new Random(7);
        for (int day = 0; day < 56; day++) {
            int base = (day % 7 == 5 || day % 7 == 6) ? 30 : 10;               // weekend peak
            d.record(new SaleRecord(day, "S1", "P1", base + rnd.nextInt(3)));
        }
        DemandAnalyser.Seasonality s = d.seasonality("P1");
        check(s.periodic() && (s.peakWeekday() == 5 || s.peakWeekday() == 6), "weekly seasonality detected: " + s);
        check(d.unusualDemand(3, 3.0).isEmpty(), "no spike in seasonal data");
        for (int day = 56; day < 59; day++) d.record(new SaleRecord(day, "S1", "P1", 120));
        check(!d.unusualDemand(3, 3.0).isEmpty(), "spike detected");
        check(d.trend("P1", 10).relativeSlopePerDay() > 0, "rising at the end");
        sys.inventory.setStoreStock("S1", "P1", 3);
        List<DemandAnalyser.ShortageAlert> sh = d.findShortages(sys.inventory, 2.0, 7);
        check(!sh.isEmpty() && sh.get(0).severity().equals("CRITICAL"), "shortage flagged");
        eq(d.topProducts(1).get(0).id(), "P1", "top product");
    }
}
