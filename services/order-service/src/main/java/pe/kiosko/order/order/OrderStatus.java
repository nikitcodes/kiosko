package pe.kiosko.order.order;

/**
 * Estados de un pedido (máquina de estados):
 *
 *   PENDING ──stock.reserved──▶ STOCK_RESERVED ──payment.completed──▶ CONFIRMED
 *      │                              │
 *      └──stock.rejected──▶ CANCELLED ◀──payment.failed──┘
 *
 * CONFIRMED y CANCELLED son estados FINALES: nada los cambia.
 */
public enum OrderStatus {
    PENDING,
    STOCK_RESERVED,
    CONFIRMED,
    CANCELLED;

    public boolean isFinal() {
        return this == CONFIRMED || this == CANCELLED;
    }
}
