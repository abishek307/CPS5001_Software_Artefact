package retail.model;

/** Immutable supplier record. */
public final class Supplier {
    private final String id;
    private final String name;
    private final int leadTimeDays;

    public Supplier(String id, String name, int leadTimeDays) {
        this.id = id;
        this.name = name;
        this.leadTimeDays = leadTimeDays;
    }
    public String getId() { return id; }
    public String getName() { return name; }
    public int getLeadTimeDays() { return leadTimeDays; }
    @Override public String toString() { return name + " (" + id + ", lead " + leadTimeDays + "d)"; }
}
