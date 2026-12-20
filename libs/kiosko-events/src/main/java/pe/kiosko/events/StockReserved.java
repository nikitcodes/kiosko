package pe.kiosko.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * EVENTO: "el stock de todo el pedido quedó reservado".  Tópico: {@link Topics#STOCK_RESERVED}
 * Productor: inventory-service.  Consumidores: payment-service (cobra) y order-service (cambia estado).
 *
 * Lleva el total para que payment-service no tenga que preguntarle nada a nadie:
 * en una arquitectura por eventos, el evento debe traer los datos que el siguiente paso necesita.
 */
public record StockReserved(
        UUID eventId,
        Instant occurredAt,
        UUID orderId,
        UUID userId,
        BigDecimal total,
        String currency) {
}
