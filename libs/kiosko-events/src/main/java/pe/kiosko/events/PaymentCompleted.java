package pe.kiosko.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * EVENTO: "el pago se realizó".  Tópico: {@link Topics#PAYMENT_COMPLETED}
 * Productor: payment-service.  Consumidores: order-service (confirma) e inventory-service
 * (convierte la reserva en descuento definitivo).
 */
public record PaymentCompleted(
        UUID eventId,
        Instant occurredAt,
        UUID orderId,
        UUID paymentId,
        BigDecimal amount) {
}
