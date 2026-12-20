package pe.kiosko.events;

import java.time.Instant;
import java.util.UUID;

/**
 * EVENTO: "el pedido quedó cancelado".  Tópico: {@link Topics#ORDER_CANCELLED}
 * Productor: order-service.  Consumidor: notification-service (envía correo con el motivo).
 */
public record OrderCancelled(
        UUID eventId,
        Instant occurredAt,
        UUID orderId,
        String userEmail,
        String reason) {
}
