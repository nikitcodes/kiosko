package pe.kiosko.inventory.stock;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.kiosko.events.OrderCreated;
import pe.kiosko.events.PaymentCompleted;
import pe.kiosko.events.PaymentFailed;
import pe.kiosko.events.Topics;
import pe.kiosko.inventory.messaging.EventJson;
import pe.kiosko.inventory.messaging.ProcessedEventGuard;

/**
 * CONSUMIDOR DE EVENTOS (lado de inventory-service). Ver explicación en order-service/OrderSagaListener.
 *   order.created     → reservar
 *   payment.completed → confirmar reserva
 *   payment.failed    → liberar reserva (compensación)
 */
@Component
public class InventoryListener {

    private final InventoryService inventory;
    private final ProcessedEventGuard guard;
    private final EventJson json;

    public InventoryListener(InventoryService inventory, ProcessedEventGuard guard, EventJson json) {
        this.inventory = inventory;
        this.guard = guard;
        this.json = json;
    }

    @KafkaListener(topics = Topics.ORDER_CREATED)
    @Transactional
    public void onOrderCreated(String payload) {
        OrderCreated event = json.read(payload, OrderCreated.class);
        if (guard.firstTime(event.eventId(), Topics.ORDER_CREATED)) {
            inventory.reserve(event);
        }
    }

    @KafkaListener(topics = Topics.PAYMENT_COMPLETED)
    @Transactional
    public void onPaymentCompleted(String payload) {
        PaymentCompleted event = json.read(payload, PaymentCompleted.class);
        if (guard.firstTime(event.eventId(), Topics.PAYMENT_COMPLETED)) {
            inventory.commit(event.orderId());
        }
    }

    @KafkaListener(topics = Topics.PAYMENT_FAILED)
    @Transactional
    public void onPaymentFailed(String payload) {
        PaymentFailed event = json.read(payload, PaymentFailed.class);
        if (guard.firstTime(event.eventId(), Topics.PAYMENT_FAILED)) {
            inventory.release(event.orderId());
        }
    }
}
