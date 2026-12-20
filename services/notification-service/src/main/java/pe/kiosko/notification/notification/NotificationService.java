package pe.kiosko.notification.notification;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.kiosko.events.OrderCancelled;
import pe.kiosko.events.OrderConfirmed;

/**
 * Arma y envía los correos de pedidos.
 * Si el envío falla, la excepción hace rollback (no queda registro en processed_events) y Kafka
 * reintenta el mensaje: el correo se intentará de nuevo.
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final String FROM = "Kiosko <pedidos@kiosko.pe>";

    private final NotificationRepository notifications;
    private final JavaMailSender mail;
    private final Clock clock;

    public NotificationService(NotificationRepository notifications, JavaMailSender mail, Clock clock) {
        this.notifications = notifications;
        this.mail = mail;
        this.clock = clock;
    }

    @Transactional
    public void orderConfirmed(OrderConfirmed event) {
        send(event.orderId(), event.userEmail(), "ORDER_CONFIRMED",
                "Tu pedido fue confirmado",
                "¡Gracias por tu compra!\n\nPedido: " + event.orderId()
                        + "\nTotal: " + event.currency() + " " + event.total()
                        + "\n\nTe avisaremos cuando salga a despacho.");
    }

    @Transactional
    public void orderCancelled(OrderCancelled event) {
        send(event.orderId(), event.userEmail(), "ORDER_CANCELLED",
                "Tu pedido fue cancelado",
                "Lo sentimos, no pudimos completar tu pedido " + event.orderId()
                        + ".\nMotivo: " + event.reason()
                        + "\n\nNo se realizó ningún cobro.");
    }

    @Transactional(readOnly = true)
    public List<NotificationView> forRecipient(String email) {
        return notifications.findTop50ByRecipientOrderBySentAtDesc(email).stream()
                .map(n -> new NotificationView(n.getId(), n.getOrderId(), n.getType(), n.getSubject(), n.getSentAt()))
                .toList();
    }

    private void send(java.util.UUID orderId, String to, String type, String subject, String body) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(FROM);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(body);
        mail.send(message);
        notifications.save(new Notification(orderId, to, type, subject, body, Instant.now(clock)));
        log.info("Correo {} enviado para el pedido {}", type, orderId);
    }

    public record NotificationView(java.util.UUID id, java.util.UUID orderId, String type, String subject, Instant sentAt) {
    }
}
