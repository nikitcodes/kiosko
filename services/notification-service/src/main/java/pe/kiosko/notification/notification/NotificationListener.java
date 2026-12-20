package pe.kiosko.notification.notification;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.kiosko.events.OrderCancelled;
import pe.kiosko.events.OrderConfirmed;
import pe.kiosko.events.Topics;
import pe.kiosko.notification.messaging.EventJson;
import pe.kiosko.notification.messaging.ProcessedEventGuard;

/** order.confirmed / order.cancelled → correo al cliente. */
@Component
public class NotificationListener {

    private final NotificationService notifications;
    private final ProcessedEventGuard guard;
    private final EventJson json;

    public NotificationListener(NotificationService notifications, ProcessedEventGuard guard, EventJson json) {
        this.notifications = notifications;
        this.guard = guard;
        this.json = json;
    }

    @KafkaListener(topics = Topics.ORDER_CONFIRMED)
    @Transactional
    public void onOrderConfirmed(String payload) {
        OrderConfirmed event = json.read(payload, OrderConfirmed.class);
        if (guard.firstTime(event.eventId(), Topics.ORDER_CONFIRMED)) {
            notifications.orderConfirmed(event);
        }
    }

    @KafkaListener(topics = Topics.ORDER_CANCELLED)
    @Transactional
    public void onOrderCancelled(String payload) {
        OrderCancelled event = json.read(payload, OrderCancelled.class);
        if (guard.firstTime(event.eventId(), Topics.ORDER_CANCELLED)) {
            notifications.orderCancelled(event);
        }
    }
}
