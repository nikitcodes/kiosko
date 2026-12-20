package pe.kiosko.events;

import java.time.Instant;
import java.util.UUID;

/**
 * EVENTO: "el pago falló".  Tópico: {@link Topics#PAYMENT_FAILED}
 * Productor: payment-service.  Consumidores: order-service (cancela) e inventory-service
 * (COMPENSACIÓN: devuelve el stock reservado).
 */
public record PaymentFailed(
        UUID eventId,
        Instant occurredAt,
        UUID orderId,
        String reason) {
}
