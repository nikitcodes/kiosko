package pe.kiosko.order.catalog;

import java.math.BigDecimal;

/**
 * Lo que order-service necesita saber de un producto (una "foto" de sus datos al momento de comprar).
 * order-service NO tiene una tabla de productos: le pregunta a catalog-service, que es el dueño.
 * Este record tiene solo los campos que usamos; Jackson ignora los demás campos del JSON.
 */
public record ProductSnapshot(String sku, String name, BigDecimal price, String currency, boolean active) {
}
