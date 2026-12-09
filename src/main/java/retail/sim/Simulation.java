package retail.sim;

import retail.algo.AllocationStrategy;
import retail.model.*;
import retail.service.*;

import java.util.*;

/**
 * Multi-day closed-loop simulation used to compare allocation strategies under scarcity.
 * Each day: (1) stores sell (lost sales if stock runs out), (2) sales feed the demand analyser,
 * (3) suppliers deliver to DCs every 3 days (quantity = scarcity x baseline network demand),
 * (4) stores below their reorder level raise requests (priority from stock cover, expected demand
 * from the analyser when forecasting is on), (5) the strategy allocates, (6) time advances 24 h.
 * A demand surge (x4 on 5 products) starts on day 40 and lasts 10 days, unknown to suppliers.
 */
public final class Simulation {
    public record Result(double lostSalesRate, double stockoutRate, double lateShare, double runtimeMs) { }

    private Simulation() { }

    public static Result run(AllocationStrategy strategy, boolean forecast, double scarcity,
                             int stores, int products, int pairs, int days, long seed) {
        long t0 = System.nanoTime();
        SupermarketSystem sys = DataGenerator.buildNetwork(3, stores, products, 5, seed);
        InventoryService inv = sys.inventory;
        sys.setStrategy(strategy);
        Random setup = new Random(seed * 31 + 7);
        List<Store> storeList = new ArrayList<>(inv.stores());
        storeList.sort(Comparator.comparing(Store::getId));
        List<String> codes = new ArrayList<>();
        for (int p = 1; p <= products; p++) codes.add(String.format("P%05d", p));
        double[] pop = new double[products];
        for (int p = 0; p < products; p++) pop[p] = 40.0 / Math.pow(1 + setup.nextInt(products), 0.8);

        int np = Math.min(pairs, products);
        int[][] chosen = new int[stores][np];
        double[][] lambda = new double[stores][np];
        double[] networkDaily = new double[products];
        for (int s = 0; s < stores; s++) {
            Store st = storeList.get(s);
            for (String c : new ArrayList<>(st.trackedProducts())) st.removeProduct(c);
            double scale = Math.exp(setup.nextGaussian() * 0.3);
            Set<Integer> used = new HashSet<>();
            for (int k = 0; k < np; k++) {
                int p;
                do { p = setup.nextInt(products); } while (!used.add(p));
                chosen[s][k] = p;
                lambda[s][k] = pop[p] * scale / 2.0;
                networkDaily[p] += lambda[s][k];
                st.setStock(codes.get(p), 120);
            }
        }
        Set<Integer> surge = new HashSet<>();
        while (surge.size() < Math.min(5, products)) surge.add(setup.nextInt(products));
        for (DistributionCentre dc : inv.distributionCentres()) {
            for (String c : new ArrayList<>(dc.trackedProducts())) dc.removeProduct(c);
            for (int p = 0; p < products; p++) {
                int q = (int) Math.round(scarcity * networkDaily[p]);
                if (q > 0) dc.setStock(codes.get(p), q);
            }
        }

        double demandTotal = 0, lostTotal = 0; long pairDays = 0, stockoutPairDays = 0;
        for (int day = 0; day < days; day++) {
            Random rnd = new Random(seed * 1_000_003L + day);
            double weekend = (day % 7 >= 5) ? 1.4 : 1.0;
            boolean surging = day >= 40 && day < 50;
            for (int s = 0; s < stores; s++) {
                Store st = storeList.get(s);
                for (int k = 0; k < np; k++) {
                    int p = chosen[s][k];
                    double lam = lambda[s][k] * weekend * (surging && surge.contains(p) ? 4.0 : 1.0);
                    int d = DataGenerator.poissonPublic(rnd, lam);
                    String code = codes.get(p);
                    int stock = st.getStock(code), sold = Math.min(stock, d);
                    if (sold != stock) st.setStock(code, stock - sold); else if (stock > 0) st.setStock(code, 0);
                    demandTotal += d; lostTotal += d - sold;
                    pairDays++; if (st.getStock(code) == 0) stockoutPairDays++;
                    if (d > 0) sys.demand.record(new SaleRecord(day, st.getId(), code, d));
                }
            }
            if (day % 3 == 0)
                for (DistributionCentre dc : inv.distributionCentres())
                    for (int p = 0; p < products; p++) {
                        int q = (int) Math.round(scarcity * networkDaily[p]);          // 3 days / 3 DCs
                        if (q > 0) inv.receiveDelivery(dc.getId(), codes.get(p), q);
                    }
            long now = sys.now() + 18 * 60;
            for (Store st : storeList) {
                for (String code : st.productsBelow(st.targetLevel())) {
                    if (!st.needsReplenishment(code)) continue;
                    int stock = st.getStock(code);
                    int prio = stock == 0 ? 5 : stock < 10 ? 4 : 2;
                    double exp = forecast ? Math.max(0.5, sys.demand.dailyDemand(st.getId(), code, 14)) : 5.0;
                    sys.requests.submit(st.getId(), code, st.requiredQuantity(code), prio, exp, now + (prio >= 4 ? 12 : 24) * 60L, now);
                }
            }
            sys.engine.allocateAll(strategy, now);
            sys.advanceTime(1440);
        }
        long shipped = sys.engine.unitsShipped();
        return new Result(lostTotal / Math.max(1, demandTotal), (double) stockoutPairDays / Math.max(1, pairDays),
                shipped == 0 ? 0 : (double) sys.engine.lateUnits() / shipped, (System.nanoTime() - t0) / 1e6);
    }
}
