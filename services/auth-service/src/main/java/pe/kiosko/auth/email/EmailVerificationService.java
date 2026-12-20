package pe.kiosko.auth.email;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.kiosko.auth.auth.AuthService;
import pe.kiosko.auth.common.ApiException;
import pe.kiosko.auth.config.AuthProperties;
import pe.kiosko.auth.user.User;
import pe.kiosko.auth.user.UserRepository;

/**
 * VERIFICACIÓN DE CORREO.
 * Flujo: registro → correo con enlace ?token=... → GET /verify-email → email_verified = true.
 * order-service revisa el claim "email_verified" del JWT y NO deja comprar sin verificar.
 * Ojo: el claim se actualiza en el SIGUIENTE token (haz refresh o login después de verificar).
 */
@Service
public class EmailVerificationService {

    private final OneTimeTokenService tokens;
    private final UserRepository users;
    private final MailService mail;
    private final AuthProperties properties;
    private final Clock clock;

    public EmailVerificationService(OneTimeTokenService tokens, UserRepository users, MailService mail,
                                    AuthProperties properties, Clock clock) {
        this.tokens = tokens;
        this.users = users;
        this.mail = mail;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public void sendVerification(User user) {
        String raw = tokens.issue(user.getId(), TokenPurpose.EMAIL_VERIFICATION, properties.emailVerificationTtl());
        mail.sendVerification(user, raw);
    }

    @Transactional
    public void verify(String rawToken) {
        UUID userId = tokens.consume(rawToken, TokenPurpose.EMAIL_VERIFICATION);
        User user = users.findById(userId).orElseThrow(ApiException::invalidToken);
        user.verifyEmail(Instant.now(clock));
    }

    /** Reenvío: respuesta idéntica exista o no el correo (no revelamos nada). */
    @Transactional
    public void resend(String email) {
        users.findByEmail(AuthService.normalizeEmail(email))
                .filter(user -> !user.isEmailVerified())
                .ifPresent(this::sendVerification);
    }
}
