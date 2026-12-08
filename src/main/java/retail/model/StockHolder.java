package retail.model;

import java.util.*;

/**
 * Abstract location holding stock (superclass of {@link Store} and {@link DistributionCentre}).
 * <p>Data structures:
 * <ul>
 *   <li>{@code stock}: HashMap productCode -> quantity, O(1) expected read/update.</li>
 *   <li>{@code byLevel}: TreeMap quantity -> set of product codes (red-black tree). Gives
 *       "products below threshold" in O(log n + k) instead of scanning all n products.</li>
 * </ul>
 */
public abstract class StockHolder {
    private final String id;
    private final String name;
    private final double x, y;
    private final HashMap<String, Integer> stock = new HashMap<>();
    private final TreeMap<Integer, HashSet<String>> byLevel = new TreeMap<>();
    private StockListener listener;

    protected StockHolder(String id, String name, double x, double y) {
        this.id = id; this.name = name; this.x = x; this.y = y;
    }
    public String getId() { return id; }
    public String getName() { return name; }
    public double getX() { return x; }
    public double getY() { return y; }
    public void setListener(StockListener l) { this.listener = l; }

    public double distanceTo(StockHolder o) { return Math.hypot(x - o.x, y - o.y); }

    /** O(1). Returns 0 for unknown products. */
    public int getStock(String code) { return stock.getOrDefault(code, 0); }
    public boolean tracks(String code) { return stock.containsKey(code); }
    public int productCount() { return stock.size(); }
    public Set<String> trackedProducts() { return Collections.unmodifiableSet(stock.keySet()); }

    /** O(log n) because of the level index. */
    public void setStock(String code, int qty) {
        if (qty < 0) throw new IllegalArgumentException("Negative stock for " + code + " at " + id);
        Integer old = stock.put(code, qty);
        int oldQty = old == null ? 0 : old;
        if (old != null) removeFromLevel(oldQty, code);
        byLevel.computeIfAbsent(qty, k -> new HashSet<>()).add(code);
        if (listener != null) listener.onStockChanged(this, code, oldQty, qty);
    }

    /** Adds delta (may be negative); fails if the result would be negative. */
    public void addStock(String code, int delta) { setStock(code, getStock(code) + delta); }

    /** Stops tracking a product entirely. */
    public void removeProduct(String code) {
        Integer old = stock.remove(code);
        if (old == null) return;
        removeFromLevel(old, code);
        if (listener != null) listener.onStockChanged(this, code, old, 0);
    }

    /** Product codes with stock strictly below threshold, ascending by stock. O(log n + k). */
    public List<String> productsBelow(int threshold) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<Integer, HashSet<String>> e : byLevel.headMap(threshold, false).entrySet())
            out.addAll(e.getValue());
        return out;
    }

    private void removeFromLevel(int qty, String code) {
        HashSet<String> set = byLevel.get(qty);
        if (set != null) { set.remove(code); if (set.isEmpty()) byLevel.remove(qty); }
    }
    @Override public String toString() { return getClass().getSimpleName() + " " + id + " (" + name + ")"; }
}
