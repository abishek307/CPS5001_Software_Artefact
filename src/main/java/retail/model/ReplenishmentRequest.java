package retail.model;

/** A store's request for more stock of one product. Times are simulation minutes. */
public final class ReplenishmentRequest {
    private final String id;
    private final String storeId;
    private final String productCode;
    private final int quantityRequired;
    private int currentStockAtCreation;
    private final int manualPriority;      // 1 (low) .. 5 (critical)
    private final long createdAt;
    private double expectedDemand;         // units per day, mutable (demand surges)
    private final long deadline;
    private int allocated;
    private RequestStatus status = RequestStatus.PENDING;
    private double score;

    public ReplenishmentRequest(String id, String storeId, String productCode, int quantityRequired,
                                int currentStock, int manualPriority, long createdAt,
                                double expectedDemand, long deadline) {
        this.id = id; this.storeId = storeId; this.productCode = productCode;
        this.quantityRequired = quantityRequired; this.currentStockAtCreation = currentStock;
        this.manualPriority = manualPriority; this.createdAt = createdAt;
        this.expectedDemand = expectedDemand; this.deadline = deadline;
    }
    public String getId() { return id; }
    public String getStoreId() { return storeId; }
    public String getProductCode() { return productCode; }
    public int getQuantityRequired() { return quantityRequired; }
    public int getCurrentStockAtCreation() { return currentStockAtCreation; }
    public int getManualPriority() { return manualPriority; }
    public long getCreatedAt() { return createdAt; }
    public double getExpectedDemand() { return expectedDemand; }
    public void setExpectedDemand(double d) { this.expectedDemand = d; }
    public long getDeadline() { return deadline; }
    public int getAllocated() { return allocated; }
    public int remaining() { return quantityRequired - allocated; }
    public RequestStatus getStatus() { return status; }
    public double getScore() { return score; }
    public void setScore(double s) { this.score = s; }
    public boolean isOpen() { return status == RequestStatus.PENDING || status == RequestStatus.PARTIAL; }

    /** Records an allocation and updates the status. */
    public void addAllocation(int qty) {
        allocated += qty;
        status = allocated >= quantityRequired ? RequestStatus.FULFILLED
               : allocated > 0 ? RequestStatus.PARTIAL : status;
    }
    public void cancel() { status = RequestStatus.CANCELLED; }
    @Override public String toString() {
        return String.format("%s[%s %s need=%d alloc=%d prio=%d score=%.3f %s]", id, storeId, productCode,
                quantityRequired, allocated, manualPriority, score, status);
    }
}
