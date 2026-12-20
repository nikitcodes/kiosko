package pe.kiosko.payment.payment;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.kiosko.events.PaymentCompleted;
import pe.kiosko.events.PaymentFailed;
import pe.kiosko.events.StockReserved;
import pe.kiosko.events.Topics;
import pe.kiosko.payment.common.ApiException;
import pe.kiosko.payment.messaging.OutboxWriter;

/**
 * Paso 3 de la saga: cobrar. El resultado (aprobado o rechazado) se guarda en payments y se
 * publica por la outbox: payment.completed o payment.failed.
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository payments;
    private final FakePaymentGateway gateway;
    private final OutboxWriter outbox;
    private final Clock clock;

    public PaymentService(PaymentRepository payments, FakePaymentGateway gateway, OutboxWriter outbox, Clock clock) {
        this.payments = payments;
        this.gateway = gateway;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Transactional
    public void charge(StockReserved event) {
        if (payments.existsByOrderId(event.orderId())) {
            return; // nunca cobrar dos veces
        }
        Instant now = Instant.now(clock);
        FakePaymentGateway.Result result = gateway.charge(event.total());
        Payment payment = new Payment(event.orderId(), event.userId(), event.total(), event.currency(),
                result.approved() ? PaymentStatus.COMPLETED : PaymentStatus.FAILED, result.reason(), now);
        payments.save(payment);

        UUID eventId = UUID.randomUUID();
        if (result.approved()) {
            outbox.append(Topics.PAYMENT_COMPLETED, event.orderId(), eventId,
                    new PaymentCompleted(eventId, now, event.orderId(), payment.getId(), event.total()));
            log.info("Pedido {}: pago APROBADO por {}", event.orderId(), event.total());
        } else {
            outbox.append(Topics.PAYMENT_FAILED, event.orderId(), eventId,
                    new PaymentFailed(eventId, now, event.orderId(), result.reason()));
            log.info("Pedido {}: pago RECHAZADO ({})", event.orderId(), result.reason());
        }
    }

    @Transactional(readOnly = true)
    public PaymentView byOrder(UUID orderId) {
        return payments.findByOrderId(orderId).map(PaymentView::from)
                .orElseThrow(() -> ApiException.notFound("No hay pago para ese pedido"));
    }

    @Transactional(readOnly = true)
    public List<PaymentView> latest() {
        return payments.findAll(PageRequest.of(0, 50, Sort.by("createdAt").descending()))
                .map(PaymentView::from).getContent();
    }

    public record PaymentView(UUID id, UUID orderId, UUID userId, java.math.BigDecimal amount, String currency,
                              PaymentStatus status, String failureReason, Instant createdAt) {
        static PaymentView from(Payment p) {
            return new PaymentView(p.getId(), p.getOrderId(), p.getUserId(), p.getAmount(), p.getCurrency(),
                    p.getStatus(), p.getFailureReason(), p.getCreatedAt());
        }
    }
}
