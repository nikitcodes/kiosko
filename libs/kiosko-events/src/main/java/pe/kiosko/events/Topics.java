package pe.kiosko.events;

/**
 * NOMBRES DE LOS TÓPICOS DE KAFKA.
 *
 * Un "tópico" es como un canal o una cola con nombre: los productores escriben mensajes en él
 * y los consumidores los leen. Tenerlos como constantes evita errores de tipeo ("order.creatd").
 *
 * Sintaxis: `final class` + constructor privado = clase de utilidades que nadie puede instanciar
 * ni heredar. `public static final String` = constante accesible como Topics.ORDER_CREATED.
 *
 * Convención de nombres: <entidad>.<hecho-en-pasado>. Un evento describe algo que YA ocurrió.
 */
public final class Topics {

    private Topics() {
    }

    /** order-service publica: se creó un pedido nuevo (estado PENDING). */
    public static final String ORDER_CREATED = "order.created";
    /** inventory-service publica: se reservó stock para todo el pedido. */
    public static final String STOCK_RESERVED = "stock.reserved";
    /** inventory-service publica: no había stock suficiente; el pedido debe cancelarse. */
    public static final String STOCK_REJECTED = "stock.rejected";
    /** payment-service publica: el cobro fue exitoso. */
    public static final String PAYMENT_COMPLETED = "payment.completed";
    /** payment-service publica: el cobro falló; inventario debe liberar la reserva (compensación). */
    public static final String PAYMENT_FAILED = "payment.failed";
    /** order-service publica: el pedido quedó confirmado (lo escucha notification-service). */
    public static final String ORDER_CONFIRMED = "order.confirmed";
    /** order-service publica: el pedido quedó cancelado (lo escucha notification-service). */
    public static final String ORDER_CANCELLED = "order.cancelled";
}
