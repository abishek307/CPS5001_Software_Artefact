package retail.service;

import retail.algo.Searching;
import retail.algo.Sorting;
import retail.ds.Trie;
import retail.model.*;

import java.util.*;

/**
 * Inventory and distribution-network manager. Owns the master data and every secondary index.
 *
 * <pre>
 * Structure                                   Purpose                              Cost
 * HashMap code -> Product                     product by code                      O(1)
 * EnumMap category -> LinkedHashSet<code>     products in category                 O(k)
 * Trie (name)                                 name-prefix search                   O(L + k)
 * sorted String[] of codes + binary search    code-prefix / range search           O(log n + k)
 * HashMap product -> (dcId -> qty)            which DCs hold a product (inverted)  O(1) + O(d)
 * HashMap product -> total DC qty             availability                         O(1)
 * HashMap product -> TreeMap level -> stores  stores low on a product              O(log n + k)
 * StockHolder.byLevel TreeMap                 products below threshold at a place  O(log n + k)
 * </pre>
 * All indexes are updated incrementally through the {@link StockListener} callback, so a stock change
 * costs O(log n) and never triggers a scan of the whole inventory.
 */
public class InventoryService implements StockListener {
    private final HashMap<String, Product> products = new HashMap<>();
    private final EnumMap<Category, LinkedHashSet<String>> byCategory = new EnumMap<>(Category.class);
    private final Trie nameIndex = new Trie();
    private final HashMap<String, Supplier> suppliers = new HashMap<>();
    private final HashMap<String, Store> stores = new HashMap<>();
    private final HashMap<String, DistributionCentre> dcs = new HashMap<>();
    private final HashMap<String, HashMap<String, Integer>> dcStockByProduct = new HashMap<>();
    private final HashMap<String, Integer> dcTotal = new HashMap<>();
    private final HashMap<String, TreeMap<Integer, HashSet<String>>> storeLevelIndex = new HashMap<>();
    private final HashMap<String, List<DistributionCentre>> nearestCache = new HashMap<>();
    private String[] sortedCodes = new String[0];
    private boolean codesDirty = false;

    // ---------------------------------------------------------------- master data
    public void addSupplier(Supplier s) { suppliers.put(s.getId(), s); }
    public Supplier getSupplier(String id) { return suppliers.get(id); }
    public Collection<Supplier> suppliers() { return suppliers.values(); }

    public void addProduct(Product p) {
        if (products.putIfAbsent(p.getCode(), p) != null) throw new IllegalArgumentException("Duplicate product " + p.getCode());
        byCategory.computeIfAbsent(p.getCategory(), c -> new LinkedHashSet<>()).add(p.getCode());
        nameIndex.insert(p.getName(), p.getCode());
        codesDirty = true;
    }

    /** Removes a product everywhere: O(h) where h = locations holding it (not the whole network). */
    public boolean removeProduct(String code) {
        Product p = products.remove(code);
        if (p == null) return false;
        byCategory.get(p.getCategory()).remove(code);
        nameIndex.remove(p.getName(), code);
        HashMap<String, Integer> dcMap = dcStockByProduct.get(code);
        if (dcMap != null) for (String dcId : new ArrayList<>(dcMap.keySet())) dcs.get(dcId).removeProduct(code);
        TreeMap<Integer, HashSet<String>> lv = storeLevelIndex.get(code);
        if (lv != null) {
            List<String> ids = new ArrayList<>();
            for (HashSet<String> s : lv.values()) ids.addAll(s);
            for (String id : ids) stores.get(id).removeProduct(code);
        }
        dcStockByProduct.remove(code); dcTotal.remove(code); storeLevelIndex.remove(code);
        codesDirty = true;
        return true;
    }

    public void addStore(Store s) {
        if (stores.putIfAbsent(s.getId(), s) != null) throw new IllegalArgumentException("Duplicate store " + s.getId());
        s.setListener(this);
    }
    public Store removeStore(String id) {
        Store s = stores.remove(id);
        if (s == null) return null;
        for (String code : new ArrayList<>(s.trackedProducts())) s.removeProduct(code);
        nearestCache.remove(id);
        return s;
    }
    public void addDistributionCentre(DistributionCentre d) {
        if (dcs.putIfAbsent(d.getId(), d) != null) throw new IllegalArgumentException("Duplicate DC " + d.getId());
        d.setListener(this);
        nearestCache.clear();
    }
    public DistributionCentre removeDistributionCentre(String id) {
        DistributionCentre d = dcs.remove(id);
        if (d == null) return null;
        for (String code : new ArrayList<>(d.trackedProducts())) d.removeProduct(code);
        nearestCache.clear();
        return d;
    }

    public Product getProduct(String code) { return products.get(code); }
    public Store getStore(String id) { return stores.get(id); }
    public DistributionCentre getDc(String id) { return dcs.get(id); }
    public Collection<Store> stores() { return stores.values(); }
    public Collection<DistributionCentre> distributionCentres() { return dcs.values(); }
    public Collection<Product> allProducts() { return products.values(); }
    public int productCount() { return products.size(); }

    // ---------------------------------------------------------------- stock updates
    /** Delivery from a supplier arriving at a DC. */
    public void receiveDelivery(String dcId, String code, int qty) {
        if (!products.containsKey(code)) throw new IllegalArgumentException("Unknown product " + code);
        dcs.get(dcId).addStock(code, qty);
    }
    public void setStoreStock(String storeId, String code, int qty) { stores.get(storeId).setStock(code, qty); }
    public void setDcStock(String dcId, String code, int qty) { dcs.get(dcId).setStock(code, qty); }

    @Override public void onStockChanged(StockHolder h, String code, int oldQty, int newQty) {
        if (h instanceof DistributionCentre) {
            HashMap<String, Integer> m = dcStockByProduct.computeIfAbsent(code, k -> new HashMap<>());
            if (newQty > 0) m.put(h.getId(), newQty); else m.remove(h.getId());
            if (m.isEmpty()) dcStockByProduct.remove(code);
            int total = dcTotal.getOrDefault(code, 0) + (newQty - oldQty);
            if (total > 0) dcTotal.put(code, total); else dcTotal.remove(code);
        } else {
            TreeMap<Integer, HashSet<String>> lv = storeLevelIndex.computeIfAbsent(code, k -> new TreeMap<>());
            HashSet<String> old = lv.get(oldQty);
            if (old != null) { old.remove(h.getId()); if (old.isEmpty()) lv.remove(oldQty); }
            if (h.tracks(code)) lv.computeIfAbsent(newQty, k -> new HashSet<>()).add(h.getId());
            if (lv.isEmpty()) storeLevelIndex.remove(code);
        }
    }

    // ---------------------------------------------------------------- queries
    public Product findByCode(String code) { return products.get(code); }

    public List<Product> findByCategory(Category c) {
        List<Product> out = new ArrayList<>();
        LinkedHashSet<String> codes = byCategory.get(c);
        if (codes != null) for (String code : codes) out.add(products.get(code));
        return out;
    }
    public List<Product> findByNamePrefix(String prefix) {
        List<Product> out = new ArrayList<>();
        for (String code : nameIndex.withPrefix(prefix)) out.add(products.get(code));
        return out;
    }
    /** Code-prefix search by binary search over a lazily rebuilt sorted array. */
    public List<Product> findByCodePrefix(String prefix) {
        ensureSortedCodes();
        List<Product> out = new ArrayList<>();
        for (String code : Searching.prefixRange(sortedCodes, prefix)) out.add(products.get(code));
        return out;
    }
    private void ensureSortedCodes() {
        if (!codesDirty) return;
        String[] arr = products.keySet().toArray(new String[0]);
        Sorting.mergeSort(arr, Comparator.naturalOrder());
        sortedCodes = arr;
        codesDirty = false;
    }

    /** Products whose stock at one location is below the threshold (ascending by stock). */
    public List<String> productsBelowThreshold(String holderId, int threshold) {
        StockHolder h = stores.containsKey(holderId) ? stores.get(holderId) : dcs.get(holderId);
        return h == null ? List.of() : h.productsBelow(threshold);
    }

    /** Stores whose stock of the product is below the threshold. O(log n + k). */
    public List<String> storesBelowThreshold(String code, int threshold) {
        List<String> out = new ArrayList<>();
        TreeMap<Integer, HashSet<String>> lv = storeLevelIndex.get(code);
        if (lv != null) for (HashSet<String> s : lv.headMap(threshold, false).values()) out.addAll(s);
        return out;
    }

    /** Distribution centres currently holding the product, largest stock first. */
    public List<DistributionCentre> dcsHolding(String code) {
        HashMap<String, Integer> m = dcStockByProduct.get(code);
        if (m == null) return List.of();
        List<DistributionCentre> out = new ArrayList<>();
        for (String id : m.keySet()) out.add(dcs.get(id));
        return Sorting.sorted(out, (a, b) -> Integer.compare(m.get(b.getId()), m.get(a.getId())));
    }

    /** Total units of the product across all DCs; 0 if the product is withdrawn. O(1). */
    public int totalAvailable(String code) {
        Product p = products.get(code);
        if (p == null || !p.isAvailable()) return 0;
        return dcTotal.getOrDefault(code, 0);
    }

    /** DCs ordered by distance from the store (cached; O(D log D) once per store). */
    public List<DistributionCentre> nearestDcs(String storeId) {
        List<DistributionCentre> cached = nearestCache.get(storeId);
        if (cached != null) return cached;
        Store s = stores.get(storeId);
        List<DistributionCentre> list = Sorting.sorted(dcs.values(), Comparator.comparingDouble(s::distanceTo));
        nearestCache.put(storeId, list);
        return list;
    }

    /** Transit time in minutes: 2 h handling + 1.2 min per distance unit. */
    public long transitMinutes(DistributionCentre dc, Store s) { return 120 + Math.round(1.2 * dc.distanceTo(s)); }
}
