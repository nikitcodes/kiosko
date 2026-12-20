package pe.kiosko.inventory.stock;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * STOCK DE UN PRODUCTO → tabla stock_items.
 *
 *   available = unidades que se pueden vender
 *   reserved  = unidades apartadas por pedidos que aún no pagan
 *
 *   reservar(3):   available -3, reserved +3
 *   confirmar(3):  reserved  -3              (el pago salió bien: se fueron de verdad)
 *   liberar(3):    available +3, reserved -3 (el pago falló: COMPENSACIÓN, vuelven a la venta)
 */
@Entity
@Table(name = "stock_items")
public class StockItem {

    @Id
    @Column(length = 40)
    private String sku;

    @Column(nullable = false)
    private int available;

    @Column(nullable = false)
    private int reserved;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected StockItem() {
    }

    public boolean canReserve(int quantity) {
        return available >= quantity;
    }

    public void reserve(int quantity, Instant now) {
        if (!canReserve(quantity)) {
            throw new IllegalStateException("Stock insuficiente para " + sku);
        }
        available -= quantity;
        reserved += quantity;
        updatedAt = now;
    }

    public void commit(int quantity, Instant now) {
        reserved -= quantity;
        updatedAt = now;
    }

    public void release(int quantity, Instant now) {
        reserved -= quantity;
        available += quantity;
        updatedAt = now;
    }

    public void restock(int newAvailable, Instant now) {
        available = newAvailable;
        updatedAt = now;
    }

    public String getSku() {
        return sku;
    }

    public int getAvailable() {
        return available;
    }

    public int getReserved() {
        return reserved;
    }
}
