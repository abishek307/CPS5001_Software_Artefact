package retail.model;

/** A stock-keeping unit. Availability can be switched off when a product is withdrawn/unavailable. */
public final class Product {
    private final String code;
    private final String name;
    private final Category category;
    private final Supplier supplier;
    private final double unitCost;
    private boolean available = true;

    public Product(String code, String name, Category category, Supplier supplier, double unitCost) {
        this.code = code;
        this.name = name;
        this.category = category;
        this.supplier = supplier;
        this.unitCost = unitCost;
    }
    public String getCode() { return code; }
    public String getName() { return name; }
    public Category getCategory() { return category; }
    public Supplier getSupplier() { return supplier; }
    public double getUnitCost() { return unitCost; }
    public boolean isAvailable() { return available; }
    public void setAvailable(boolean available) { this.available = available; }
    @Override public String toString() { return code + " " + name + " [" + category + "]"; }
}
