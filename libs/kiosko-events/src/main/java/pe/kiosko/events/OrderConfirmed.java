package pe.kiosko.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * EVENTO: "el pedido quedó confirmado".  Tópico: {@link Topics#ORDER_CONFIRMED}
 * Productor: order-service.  Consumidor: notification-service (envía correo).
 */
public record OrderConfirmed(
        UUID eventId,
        Instant occurredAt,
        UUID orderId,
        String userEmail,
        BigDecimal total,
        String currency) {
}
