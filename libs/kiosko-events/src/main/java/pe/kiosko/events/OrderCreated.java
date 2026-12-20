package pe.kiosko.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * EVENTO: "se creó un pedido".  Tópico: {@link Topics#ORDER_CREATED}
 * Productor: order-service.  Consumidor: inventory-service (reserva stock).
 *
 * Sintaxis: un `record` es una clase inmutable de datos. Java genera automáticamente el constructor,
 * los "getters" (orderId(), items()...), equals, hashCode y toString. Perfecto para mensajes,
 * porque un evento nunca debe cambiar después de creado.
 *
 * @param eventId    identificador único del EVENTO (no del pedido). Sirve para detectar duplicados.
 * @param occurredAt cuándo ocurrió el hecho.
 * @param orderId    id del pedido en order-service.
 * @param userId     id del usuario (viene del claim "sub" del JWT).
 * @param userEmail  correo del usuario, para las notificaciones.
 * @param items      productos y cantidades pedidas.
 * @param total      monto total ya calculado con los precios de catalog-service.
 * @param currency   moneda, por ejemplo "PEN".
 */
public record OrderCreated(
        UUID eventId,
        Instant occurredAt,
        UUID orderId,
        UUID userId,
        String userEmail,
        List<Item> items,
        BigDecimal total,
        String currency) {

    /** Un record puede tener records anidados. Se usa como OrderCreated.Item. */
    public record Item(String sku, int quantity, BigDecimal unitPrice) {
    }
}
