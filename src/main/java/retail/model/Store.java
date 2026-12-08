package retail.model;

import java.util.HashMap;

/** A retail store with reorder (trigger) and target (order-up-to) levels. */
public final class Store extends StockHolder {
    private int defaultReorderLevel;
    private int defaultTargetLevel;
    private final HashMap<String, Integer> reorderOverride = new HashMap<>();

    public Store(String id, String name, double x, double y, int reorderLevel, int targetLevel) {
        super(id, name, x, y);
        this.defaultReorderLevel = reorderLevel;
        this.defaultTargetLevel = targetLevel;
    }
    public int reorderLevel(String code) { return reorderOverride.getOrDefault(code, defaultReorderLevel); }
    public void setReorderLevel(String code, int level) { reorderOverride.put(code, level); }
    public int targetLevel() { return defaultTargetLevel; }
    public boolean needsReplenishment(String code) { return getStock(code) < reorderLevel(code); }
    /** Quantity required to restore the product to target level (order-up-to policy). */
    public int requiredQuantity(String code) { return Math.max(0, defaultTargetLevel - getStock(code)); }
}
