package retail.service;

import retail.algo.*;
import retail.model.*;

import java.util.*;

/**
 * Facade combining inventory, requests, allocation and demand analysis, and exposing the dynamic
 * events of normal operation. Every event touches only the data it concerns.
 */
public class SupermarketSystem {
    public final InventoryService inventory = new InventoryService();
    public final DemandAnalyser demand = new DemandAnalyser();
    public final RequestManager requests;
    public final AllocationEngine engine;
    private AllocationStrategy defaultStrategy = new WeightedFairShareStrategy();
    private long now = 0;

    public SupermarketSystem() { this(ScoringWeights.defaults()); }
    public SupermarketSystem(ScoringWeights w) {
        requests = new RequestManager(inventory, w);
        engine = new AllocationEngine(inventory, requests);
    }
    public long now() { return now; }
    public void setStrategy(AllocationStrategy s) { this.defaultStrategy = s; }
    public AllocationStrategy strategy() { return defaultStrategy; }

    /** Advances simulation time: delivers arrived shipments and refreshes priorities (O(n)). */
    public void advanceTime(long minutes) {
        now += minutes;
        engine.advanceTo(now);
        requests.refreshAll(now);
    }

    // ---------------------------------------------------------------- dynamic events
    /** Delivery arrives at a DC: only requests for that product are retried. */
    public int onDelivery(String dcId, String code, int qty) {
        inventory.receiveDelivery(dcId, code, qty);
        return engine.allocateProduct(code, defaultStrategy, now);
    }
    /** New urgent request: scored, inserted in O(log n) and the product re-allocated immediately. */
    public ReplenishmentRequest onUrgentRequest(String storeId, String code, int qty, double expectedDemand, long deadlineMinutesFromNow) {
        ReplenishmentRequest r = requests.submit(storeId, code, qty, 5, expectedDemand, now + deadlineMinutesFromNow, now);
        if (r != null) engine.allocateProduct(code, defaultStrategy, now);
        return r;
    }
    /** Product withdrawn: it is excluded from allocation; its open requests stay queued (on hold). */
    public void onProductUnavailable(String code) {
        Product p = inventory.getProduct(code);
        if (p != null) p.setAvailable(false);
    }
    public int onProductAvailableAgain(String code) {
        Product p = inventory.getProduct(code);
        if (p != null) p.setAvailable(true);
        return engine.allocateProduct(code, defaultStrategy, now);
    }
    /** A DC runs out: the inverted index drops it automatically; returns whether stock remains elsewhere. */
    public boolean onDcStockout(String dcId, String code) {
        inventory.setDcStock(dcId, code, 0);
        return inventory.totalAvailable(code) > 0;
    }
    public boolean onCancelRequest(String requestId) { return requests.cancel(requestId); }
    /** Demand unexpectedly increases: only that product's open requests are re-scored. */
    public int onDemandSurge(String code, double multiplier) { return requests.reprioritiseProduct(code, multiplier, now); }
}
