package retail.model;

/** One day's sales of a product at a store. */
public record SaleRecord(int day, String storeId, String productCode, int quantity) { }
