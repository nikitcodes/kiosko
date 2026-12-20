package pe.kiosko.order.order;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.kiosko.events.PaymentCompleted;
import pe.kiosko.events.PaymentFailed;
import pe.kiosko.events.StockRejected;
import pe.kiosko.events.StockReserved;
import pe.kiosko.events.Topics;
import pe.kiosko.order.messaging.EventJson;
import pe.kiosko.order.messaging.ProcessedEventGuard;

/**
 * CONSUMIDOR DE EVENTOS DE LA SAGA (lado de order-service).
 *
 * @KafkaListener(topics = ...): Spring crea un consumidor de Kafka que llama a este método por cada
 * mensaje del tópico. El grupo de consumidores es "order-service" (spring.kafka.consumer.group-id):
 * si levantas 2 instancias, Kafka reparte las particiones entre ellas.
 *
 * El método recibe el texto JSON (String) y lo convertimos al record con EventJson.
 * @Transactional: idempotencia + cambio de estado + outbox en UNA transacción. El offset del mensaje
 * se confirma en Kafka recién cuando el método termina bien; si lanza excepción, Kafka lo reentrega.
 */
@Component
public class OrderSagaListener {

    private final OrderService orders;
    private final ProcessedEventGuard guard;
    private final EventJson json;

    public OrderSagaListener(OrderService orders, ProcessedEventGuard guard, EventJson json) {
        this.orders = orders;
        this.guard = guard;
        this.json = json;
    }

    @KafkaListener(topics = Topics.STOCK_RESERVED)
    @Transactional
    public void onStockReserved(String payload) {
        StockReserved event = json.read(payload, StockReserved.class);
        if (guard.firstTime(event.eventId(), Topics.STOCK_RESERVED)) {
            orders.markStockReserved(event.orderId());
        }
    }

    @KafkaListener(topics = Topics.STOCK_REJECTED)
    @Transactional
    public void onStockRejected(String payload) {
        StockRejected event = json.read(payload, StockRejected.class);
        if (guard.firstTime(event.eventId(), Topics.STOCK_REJECTED)) {
            orders.cancel(event.orderId(), event.reason());
        }
    }

    @KafkaListener(topics = Topics.PAYMENT_COMPLETED)
    @Transactional
    public void onPaymentCompleted(String payload) {
        PaymentCompleted event = json.read(payload, PaymentCompleted.class);
        if (guard.firstTime(event.eventId(), Topics.PAYMENT_COMPLETED)) {
            orders.confirm(event.orderId(), event.amount());
        }
    }

    @KafkaListener(topics = Topics.PAYMENT_FAILED)
    @Transactional
    public void onPaymentFailed(String payload) {
        PaymentFailed event = json.read(payload, PaymentFailed.class);
        if (guard.firstTime(event.eventId(), Topics.PAYMENT_FAILED)) {
            orders.cancel(event.orderId(), "Pago rechazado: " + event.reason());
        }
    }
}
