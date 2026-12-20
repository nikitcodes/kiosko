package pe.kiosko.events;

import java.time.Instant;
import java.util.UUID;

/**
 * EVENTO: "no hay stock suficiente".  Tópico: {@link Topics#STOCK_REJECTED}
 * Productor: inventory-service.  Consumidor: order-service (cancela el pedido).
 */
public record StockRejected(
        UUID eventId,
        Instant occurredAt,
        UUID orderId,
        String reason) {
}
