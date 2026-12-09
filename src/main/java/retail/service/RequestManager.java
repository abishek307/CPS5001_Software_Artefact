package retail.service;

import retail.algo.TopK;
import retail.ds.IndexedMaxHeap;
import retail.model.*;

import java.util.*;

/**
 * Replenishment-request manager.
 * <p>Open requests live in an {@link IndexedMaxHeap} ordered by a multi-factor priority score:
 * <pre>
 * score = w1*deadlineUrgency + w2*coverUrgency + w3*manualPriority + w4*demandPressure + w5*aging
 *   deadlineUrgency = 1 / (1 + hoursToDeadline/24)         (1 once overdue)
 *   coverUrgency    = 1 / (1 + currentStock/expectedDemand) (days of cover left; 1 when out of stock)
 *   manualPriority  = priority / 5
 *   demandPressure  = d / (d + 20) with d = expected daily demand
 *   aging           = min(1, hoursWaiting / 72)             (prevents starvation of low priority)
 * </pre>
 * Secondary indexes make every dynamic event local: pendingByProduct (re-prioritise / allocate one
 * product), outstandingByStore (ranking stores by unmet need) and openByStoreProduct (no duplicates).
 */
public class RequestManager {
    private final InventoryService inventory;
    private final ScoringWeights weights;
    private final HashMap<String, ReplenishmentRequest> requests = new HashMap<>();
    private final IndexedMaxHeap<String> heap = new IndexedMaxHeap<>();
    private final HashMap<String, HashSet<String>> pendingByProduct = new HashMap<>();
    private final HashMap<String, Integer> outstandingByStore = new HashMap<>();
    private final HashSet<String> openByStoreProduct = new HashSet<>();
    private long nextId = 1;

    public RequestManager(InventoryService inventory, ScoringWeights weights) {
        this.inventory = inventory;
        this.weights = weights;
    }

    // ------------------------------------------------------------ scoring
    public double score(ReplenishmentRequest r, long now) {
        Store s = inventory.getStore(r.getStoreId());
        int stock = s == null ? r.getCurrentStockAtCreation() : s.getStock(r.getProductCode());
        double hoursLeft = (r.getDeadline() - now) / 60.0;
        double deadline = hoursLeft <= 0 ? 1.0 : 1.0 / (1.0 + hoursLeft / 24.0);
        double coverDays = stock / Math.max(r.getExpectedDemand(), 0.1);
        double cover = 1.0 / (1.0 + coverDays);
        double demand = r.getExpectedDemand() / (r.getExpectedDemand() + 20.0);
        double manual = r.getManualPriority() / 5.0;
        double aging = Math.min(1.0, Math.max(0, now - r.getCreatedAt()) / 60.0 / 72.0);
        double v = weights.deadline() * deadline + weights.cover() * cover + weights.manual() * manual
                 + weights.demand() * demand + weights.aging() * aging;
        return Math.max(v, 1e-6);
    }

    // ------------------------------------------------------------ registration
    /** Registers a request: O(log n). Returns null if an open request for the same store+product exists. */
    public ReplenishmentRequest submit(String storeId, String code, int qty, int manualPriority,
                                       double expectedDemand, long deadline, long now) {
        Store s = inventory.getStore(storeId);
        if (s == null || inventory.getProduct(code) == null) throw new IllegalArgumentException("Unknown store/product");
        if (qty <= 0) throw new IllegalArgumentException("Quantity must be positive");
        if (!openByStoreProduct.add(storeId + "|" + code)) return null;
        ReplenishmentRequest r = new ReplenishmentRequest("R" + (nextId++), storeId, code, qty,
                s.getStock(code), manualPriority, now, expectedDemand, deadline);
        r.setScore(score(r, now));
        requests.put(r.getId(), r);
        heap.insert(r.getId(), r.getScore());
        pendingByProduct.computeIfAbsent(code, k -> new HashSet<>()).add(r.getId());
        outstandingByStore.merge(storeId, qty, Integer::sum);
        return r;
    }

    /** Raises a request for each product the store holds below its reorder level. Scans the store's
     *  low-stock index only (O(log n + k)), not its entire catalogue. */
    public List<ReplenishmentRequest> autoReplenish(String storeId, long now, DemandAnalyser demand, int manualPriority) {
        Store s = inventory.getStore(storeId);
        List<ReplenishmentRequest> out = new ArrayList<>();
        int maxLevel = s.targetLevel();           // upper bound on any per-product reorder level
        for (String code : s.productsBelow(maxLevel)) {
            if (!s.needsReplenishment(code) || !inventory.getProduct(code).isAvailable()) continue;
            double d = demand == null ? 5.0 : Math.max(0.5, demand.dailyDemand(storeId, code, 14));
            long deadline = now + (long) (Math.max(12.0, Math.min(72.0, 36.0 - 6 * manualPriority)) * 60);
            ReplenishmentRequest r = submit(storeId, code, s.requiredQuantity(code), manualPriority, d, deadline, now);
            if (r != null) out.add(r);
        }
        return out;
    }

    // ------------------------------------------------------------ lookup
    public ReplenishmentRequest get(String id) { return requests.get(id); }
    public int openCount() { return heap.size(); }
    public ReplenishmentRequest peekTop() { String id = heap.peek(); return id == null ? null : requests.get(id); }

    /** Open requests for one product (arbitrary order). */
    public List<ReplenishmentRequest> openForProduct(String code) {
        HashSet<String> ids = pendingByProduct.get(code);
        List<ReplenishmentRequest> out = new ArrayList<>();
        if (ids != null) for (String id : ids) out.add(requests.get(id));
        return out;
    }
    public Set<String> productsWithOpenRequests() { return pendingByProduct.keySet(); }
    public List<ReplenishmentRequest> openRequests() {
        List<ReplenishmentRequest> out = new ArrayList<>();
        for (String id : heap.keys()) out.add(requests.get(id));
        return out;
    }
    /** Removes and returns the highest-priority open request. O(log n). */
    public ReplenishmentRequest pollTop() {
        String id = heap.poll();
        return id == null ? null : requests.get(id);
    }
    /** Puts a polled but still open request back. O(log n). */
    public void reinsert(ReplenishmentRequest r, long now) {
        r.setScore(score(r, now));
        heap.insert(r.getId(), r.getScore());
    }

    // ------------------------------------------------------------ dynamic changes
    /** Cancels a request in O(log n) and updates all indexes. */
    public boolean cancel(String id) {
        ReplenishmentRequest r = requests.get(id);
        if (r == null || !r.isOpen()) return false;
        closeIndexes(r);
        r.cancel();
        return true;
    }

    /** Applies an allocation of qty units: updates request state, indexes and heap position. */
    public void applyAllocation(ReplenishmentRequest r, int qty, long now) {
        if (qty <= 0) return;
        r.addAllocation(qty);
        outstandingByStore.merge(r.getStoreId(), -qty, Integer::sum);
        if (r.getStatus() == RequestStatus.FULFILLED) closeIndexes(r);
        else if (heap.contains(r.getId())) { r.setScore(score(r, now)); heap.update(r.getId(), r.getScore()); }
    }

    private void closeIndexes(ReplenishmentRequest r) {
        heap.remove(r.getId());
        HashSet<String> ids = pendingByProduct.get(r.getProductCode());
        if (ids != null) { ids.remove(r.getId()); if (ids.isEmpty()) pendingByProduct.remove(r.getProductCode()); }
        openByStoreProduct.remove(r.getStoreId() + "|" + r.getProductCode());
        if (r.getStatus() != RequestStatus.FULFILLED)       // cancelled: release the unmet quantity
            outstandingByStore.merge(r.getStoreId(), -r.remaining(), Integer::sum);
    }

    /** Re-scores only the open requests of one product (e.g. after a demand surge): O(k log n). */
    public int reprioritiseProduct(String code, double demandMultiplier, long now) {
        int n = 0;
        for (ReplenishmentRequest r : openForProduct(code)) {
            if (demandMultiplier != 1.0) r.setExpectedDemand(r.getExpectedDemand() * demandMultiplier);
            r.setScore(score(r, now));
            heap.update(r.getId(), r.getScore());
            n++;
        }
        return n;
    }

    /** Re-scores every open request (time passes: deadlines approach, aging grows). O(n) via bottom-up heapify. */
    public void refreshAll(long now) {
        heap.rebuild(id -> {
            ReplenishmentRequest r = requests.get(id);
            r.setScore(score(r, now));
            return r.getScore();
        });
    }

    // ------------------------------------------------------------ reporting
    /** Stores with the greatest outstanding (unmet) units; O(S log k). */
    public List<Map.Entry<String, Integer>> storesWithGreatestNeed(int k) {
        return TopK.largest(outstandingByStore.entrySet(), k, Map.Entry.comparingByValue());
    }
    public int outstandingUnits(String storeId) { return outstandingByStore.getOrDefault(storeId, 0); }
}
