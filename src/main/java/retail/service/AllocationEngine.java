package retail.service;

import retail.algo.AllocationStrategy;
import retail.algo.Sorting;
import retail.model.*;

import java.util.*;

/**
 * Allocates DC stock to open requests and tracks shipments in transit.
 * <p>Two modes:
 * <ul>
 *   <li>{@link #processInPriorityOrder}: online mode, pops requests from the priority heap and serves
 *       each from the nearest DCs that still have stock (greedy, O(n log n)).</li>
 *   <li>{@link #allocateProduct}/{@link #allocateAll}: batch mode, groups competing requests by product
 *       and lets a pluggable {@link AllocationStrategy} split the scarce supply.</li>
 * </ul>
 * Stock leaves the DC when allocated and reaches the store when the shipment arrives
 * ({@link #advanceTo}). Requests that cannot be (fully) served stay open as PARTIAL/PENDING backorders.
 */
public class AllocationEngine {
    private final InventoryService inventory;
    private final RequestManager requests;
    private final PriorityQueue<Shipment> inTransit = new PriorityQueue<>(Comparator.comparingLong(Shipment::eta));
    private long unitsShipped = 0, lateUnits = 0, shipments = 0;

    public AllocationEngine(InventoryService inventory, RequestManager requests) {
        this.inventory = inventory;
        this.requests = requests;
    }

    public long unitsShipped() { return unitsShipped; }
    public long lateUnits() { return lateUnits; }
    public long shipmentCount() { return shipments; }
    public int inTransitCount() { return inTransit.size(); }
    /** Read-only copy of the shipments currently in transit (for audits and tests). */
    public List<Shipment> snapshotInTransit() { return new ArrayList<>(inTransit); }

    // ------------------------------------------------------------ online priority mode
    /** Serves open requests strictly in priority order. Unserved requests are re-queued afterwards. */
    public int processInPriorityOrder(long now) {
        List<ReplenishmentRequest> blocked = new ArrayList<>();
        int served = 0;
        ReplenishmentRequest r;
        while ((r = requests.pollTop()) != null) {
            int got = source(r, r.remaining(), now);
            if (got > 0) { requests.applyAllocation(r, got, now); served++; }
            if (r.isOpen()) blocked.add(r);                 // partially served or no stock: stays open
        }
        for (ReplenishmentRequest b : blocked) requests.reinsert(b, now);
        return served;
    }

    // ------------------------------------------------------------ batch mode
    /** Splits the available stock of ONE product between all its open requests. O(k log k + k*d). */
    public int allocateProduct(String code, AllocationStrategy strategy, long now) {
        int supply = inventory.totalAvailable(code);               // O(1): skip products with no stock
        if (supply <= 0) return 0;
        List<ReplenishmentRequest> open = requests.openForProduct(code);
        if (open.isEmpty()) return 0;
        int n = open.size();
        int[] need = new int[n];
        double[] w = new double[n];
        long[] created = new long[n];
        for (int i = 0; i < n; i++) {
            ReplenishmentRequest r = open.get(i);
            need[i] = r.remaining();
            r.setScore(requests.score(r, now));
            w[i] = r.getScore();
            created[i] = r.getCreatedAt();
        }
        int[] x = strategy.allocate(supply, need, w, created);
        // source in descending priority so urgent requests get the nearest DC
        Integer[] order = AllocationStrategy.orderDescending(w);
        int total = 0;
        for (int i : order) {
            if (x[i] <= 0) continue;
            int got = source(open.get(i), x[i], now);
            requests.applyAllocation(open.get(i), got, now);
            total += got;
        }
        return total;
    }

    /** Runs a strategy for every product that has open requests. */
    public int allocateAll(AllocationStrategy strategy, long now) {
        int total = 0;
        for (String code : new ArrayList<>(requests.productsWithOpenRequests())) total += allocateProduct(code, strategy, now);
        return total;
    }

    // ------------------------------------------------------------ sourcing and shipments
    /** Takes up to qty units from the nearest DCs with stock; creates shipments. Returns units sourced. */
    int source(ReplenishmentRequest r, int qty, long now) {
        if (qty <= 0) return 0;
        Product p = inventory.getProduct(r.getProductCode());
        if (p == null || !p.isAvailable()) return 0;
        Store store = inventory.getStore(r.getStoreId());
        if (store == null) return 0;
        int left = qty;
        for (DistributionCentre dc : inventory.nearestDcs(store.getId())) {
            if (left <= 0) break;
            int have = dc.getStock(r.getProductCode());
            if (have <= 0) continue;
            int take = Math.min(have, left);
            dc.addStock(r.getProductCode(), -take);            // inventory updated immediately
            long eta = now + inventory.transitMinutes(dc, store);
            inTransit.add(new Shipment(r.getId(), dc.getId(), store.getId(), r.getProductCode(), take, now, eta));
            unitsShipped += take; shipments++;
            if (eta > r.getDeadline()) lateUnits += take;
            left -= take;
        }
        return qty - left;
    }

    /** Delivers every shipment whose ETA has passed to its store. O(m log s). */
    public int advanceTo(long now) {
        int delivered = 0;
        while (!inTransit.isEmpty() && inTransit.peek().eta() <= now) {
            Shipment s = inTransit.poll();
            Store st = inventory.getStore(s.storeId());
            if (st != null && inventory.getProduct(s.productCode()) != null) st.addStock(s.productCode(), s.quantity());
            delivered++;
        }
        return delivered;
    }
}
