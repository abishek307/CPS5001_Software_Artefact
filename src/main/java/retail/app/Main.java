package retail.app;

import retail.algo.*;
import retail.model.*;
import retail.service.*;
import retail.sim.DataGenerator;

import java.util.*;

/** Console demonstration of every requirement area. Run: java -cp out retail.app.Main */
public final class Main {
    public static void main(String[] args) {
        section("1. Network and inventory operations");
        SupermarketSystem sys = DataGenerator.buildNetwork(3, 12, 60, 5, 42);
        InventoryService inv = sys.inventory;
        System.out.printf("Network: %d DCs, %d stores, %d products%n", inv.distributionCentres().size(), inv.stores().size(), inv.productCount());
        System.out.println("By code        : " + inv.findByCode("P00007"));
        System.out.println("By category    : " + inv.findByCategory(Category.DAIRY).size() + " DAIRY products");
        System.out.println("By name prefix : " + names(inv.findByNamePrefix("organic")));
        System.out.println("By code prefix : " + inv.findByCodePrefix("P0001").size() + " products start with P0001");
        System.out.println("Low stock at S0001 (<20): " + inv.productsBelowThreshold("S0001", 20));
        System.out.println("Stores low on P00007 (<20): " + inv.storesBelowThreshold("P00007", 20));
        System.out.println("DCs holding P00007: " + inv.dcsHolding("P00007"));
        Product extra = new Product("P99999", "Demo Oat Drink", Category.BEVERAGES, inv.getSupplier("SUP1"), 1.8);
        inv.addProduct(extra);
        inv.receiveDelivery("DC01", "P99999", 500);
        System.out.println("Added P99999, DC01 stock = " + inv.getDc("DC01").getStock("P99999") + ", total available = " + inv.totalAvailable("P99999"));
        inv.removeProduct("P99999");
        System.out.println("Removed P99999, found = " + inv.findByCode("P99999"));

        section("2. Demand analysis (60 simulated days)");
        List<SaleRecord> sales = DataGenerator.generateSales(sys, 60, 25, 7);
        sys.demand.recordAll(sales);
        System.out.println("Sales records ingested: " + sales.size());
        System.out.println("Top-5 products     : " + fmtRanked(sys.demand.topProducts(5)));
        System.out.println("Bottom-3 products  : " + fmtRanked(sys.demand.bottomProducts(3)));
        System.out.println("Consistently high-demand stores (top quartile >= 75% of weeks): " + fmtRanked(sys.demand.consistentlyHighDemandStores(0.75)));
        for (DemandAnalyser.Ranked r : sys.demand.topProducts(40)) {
            DemandAnalyser.Seasonality s = sys.demand.seasonality(r.id());
            if (s.periodic()) { System.out.printf("Periodic demand    : %s peaks on weekday %d (index %.2f, lag-7 r=%.2f)%n", r.id(), s.peakWeekday(), s.peakIndex(), s.lag7Autocorrelation()); break; }
        }
        for (DemandAnalyser.DemandAlert a : sys.demand.unusualDemand(3, 4.0).subList(0, Math.min(3, sys.demand.unusualDemand(3, 4.0).size())))
            System.out.printf("Unusual demand     : %s recent %.1f/day vs baseline %.1f/day (z=%.1f)%n", a.productCode(), a.recentMean(), a.baselineMean(), a.zScore());
        for (DemandAnalyser.Trend t : sys.demand.risingProducts(21, 3))
            System.out.printf("Rising trend       : %s +%.1f%% per day%n", t.productCode(), t.relativeSlopePerDay() * 100);
        List<DemandAnalyser.ShortageAlert> sh = sys.demand.findShortages(inv, 2.0, 14);
        System.out.println("Emerging shortages (<2 days cover): " + sh.size());
        for (DemandAnalyser.ShortageAlert a : sh.subList(0, Math.min(3, sh.size())))
            System.out.printf("   %s %s stock=%d demand=%.1f/day cover=%.1f d [%s]%n", a.storeId(), a.productCode(), a.stock(), a.dailyDemand(), a.coverDays(), a.severity());
        System.out.println("Demand histogram (top 8 products, units):");
        List<DemandAnalyser.Ranked> top8 = sys.demand.topProducts(8);
        double max = top8.get(0).value();
        for (DemandAnalyser.Ranked r : top8) System.out.printf("  %s %-30s %.0f%n", r.id(), "#".repeat((int) Math.max(1, 30 * r.value() / max)), r.value());

        section("3. Replenishment requests and priority queue");
        for (Store s : inv.stores()) sys.requests.autoReplenish(s.getId(), sys.now(), sys.demand, 2);
        System.out.println("Open requests: " + sys.requests.openCount());
        System.out.println("Highest priority request: " + sys.requests.peekTop());
        System.out.println("Stores with greatest outstanding need: " + sys.requests.storesWithGreatestNeed(3));

        section("4. Worked allocation example: 500 units, five stores need 750");
        int[] need = {200, 100, 150, 180, 120};
        double[] w = {0.90, 0.35, 0.60, 0.25, 0.80};
        long[] created = {10, 20, 30, 40, 50};
        for (AllocationStrategy s : List.of(new FcfsStrategy(), new PriorityGreedyStrategy(), new ValueDensityStrategy(), new WeightedFairShareStrategy())) {
            int[] x = s.allocate(500, need, w, created);
            AllocationMetrics m = AllocationMetrics.of(x, need, w);
            System.out.printf("%-18s %s fill=%.2f weighted=%.3f jain=%.3f unserved=%.0f%%%n", s.name(), Arrays.toString(x), m.fillRate(), m.weightedFill(), m.jain(), m.unserved() * 100);
        }

        section("5. Processing, partial fulfilment and dynamic events");
        // Create scarcity: the product with most open requests keeps only 40% of what is needed
        String scarce = null; int most = 0;
        for (String c : sys.requests.productsWithOpenRequests()) {
            int k = sys.requests.openForProduct(c).size();
            if (k > most) { most = k; scarce = c; }
        }
        int totalNeed = 0;
        for (ReplenishmentRequest r : sys.requests.openForProduct(scarce)) totalNeed += r.remaining();
        for (DistributionCentre dc : inv.distributionCentres()) dc.setStock(scarce, 0);
        inv.getDc("DC02").setStock(scarce, (int) (totalNeed * 0.4));
        System.out.printf("Scarce product %s: %d requests need %d units, DC supply %d%n", scarce, most, totalNeed, inv.totalAvailable(scarce));
        int shipped = sys.engine.allocateAll(sys.strategy(), sys.now());
        System.out.println("Units allocated by weighted fair share: " + shipped + "; shipments in transit: " + sys.engine.inTransitCount());
        for (ReplenishmentRequest r : sys.requests.openForProduct(scarce)) System.out.println("   " + r);
        System.out.println("Open requests after allocation: " + sys.requests.openCount());
        sys.advanceTime(24 * 60);
        System.out.println("After 24h: in transit = " + sys.engine.inTransitCount() + ", late units = " + sys.engine.lateUnits());

        System.out.println("Event: demand surge x3 on " + scarce + " -> re-scored " + sys.onDemandSurge(scarce, 3.0) + " requests (only that product)");
        System.out.println("Event: delivery of 800 units at DC01 -> allocated " + sys.onDelivery("DC01", scarce, 800) + " units");
        for (ReplenishmentRequest r : sys.requests.openForProduct(scarce)) System.out.println("   still open: " + r);
        ReplenishmentRequest urgent = sys.onUrgentRequest("S0003", "P00020", 90, 25, 8 * 60);
        System.out.println("Event: urgent request -> " + (urgent == null ? "duplicate open request ignored" : urgent));
        sys.onProductUnavailable("P00033");
        System.out.println("Event: P00033 withdrawn -> available stock reported = " + inv.totalAvailable("P00033"));
        ReplenishmentRequest held = sys.requests.submit("S0002", "P00033", 40, 3, 5, sys.now() + 2880, sys.now());
        System.out.println("Request for withdrawn product stays on hold: " + held.getStatus() + ", allocation = " + sys.engine.allocateProduct("P00033", sys.strategy(), sys.now()));
        System.out.println("Event: cancel it -> " + sys.onCancelRequest(held.getId()));
        System.out.println("Event: DC02 stock-out of " + scarce + " -> stock remains elsewhere = " + sys.onDcStockout("DC02", scarce));
    }
    private static void section(String t) { System.out.println("\n=== " + t + " ==="); }
    private static String fmtRanked(List<DemandAnalyser.Ranked> l) {
        StringBuilder sb = new StringBuilder();
        for (DemandAnalyser.Ranked r : l) sb.append(String.format("%s(%.2f) ", r.id(), r.value()));
        return sb.toString().trim();
    }
    private static String names(List<Product> l) {
        List<String> n = new ArrayList<>();
        for (Product p : l) { if (n.size() < 3) n.add(p.getName()); }
        return l.size() + " matches e.g. " + n;
    }
}
