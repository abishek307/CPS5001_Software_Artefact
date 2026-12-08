package retail.model;

/** Stock in transit from a distribution centre to a store. */
public record Shipment(String requestId, String dcId, String storeId, String productCode,
                       int quantity, long departAt, long eta) { }
