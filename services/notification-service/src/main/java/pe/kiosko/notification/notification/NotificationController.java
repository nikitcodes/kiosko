package pe.kiosko.notification.notification;

import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pe.kiosko.notification.notification.NotificationService.NotificationView;

/** GET /api/notifications/me → mis correos (filtra por el claim "email" del JWT). */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notifications;

    public NotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    @GetMapping("/me")
    public List<NotificationView> mine(@AuthenticationPrincipal Jwt jwt) {
        return notifications.forRecipient(jwt.getClaimAsString("email"));
    }
}
