package pe.kiosko.payment.payment;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.kiosko.events.StockReserved;
import pe.kiosko.events.Topics;
import pe.kiosko.payment.messaging.EventJson;
import pe.kiosko.payment.messaging.ProcessedEventGuard;

/** stock.reserved → cobrar. */
@Component
public class PaymentListener {

    private final PaymentService payments;
    private final ProcessedEventGuard guard;
    private final EventJson json;

    public PaymentListener(PaymentService payments, ProcessedEventGuard guard, EventJson json) {
        this.payments = payments;
        this.guard = guard;
        this.json = json;
    }

    @KafkaListener(topics = Topics.STOCK_RESERVED)
    @Transactional
    public void onStockReserved(String payload) {
        StockReserved event = json.read(payload, StockReserved.class);
        if (guard.firstTime(event.eventId(), Topics.STOCK_RESERVED)) {
            payments.charge(event);
        }
    }
}
