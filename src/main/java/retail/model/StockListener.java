package retail.model;

/** Observer notified whenever a holder's stock level changes (keeps secondary indexes consistent). */
public interface StockListener {
    void onStockChanged(StockHolder holder, String productCode, int oldQty, int newQty);
}
