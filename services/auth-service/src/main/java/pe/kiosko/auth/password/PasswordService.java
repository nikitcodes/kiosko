package pe.kiosko.auth.password;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.kiosko.auth.auth.AuthService;
import pe.kiosko.auth.common.ApiException;
import pe.kiosko.auth.config.AuthProperties;
import pe.kiosko.auth.email.MailService;
import pe.kiosko.auth.email.OneTimeTokenService;
import pe.kiosko.auth.email.TokenPurpose;
import pe.kiosko.auth.token.RefreshTokenService;
import pe.kiosko.auth.user.User;
import pe.kiosko.auth.user.UserRepository;

/**
 * RECUPERAR Y CAMBIAR CONTRASEÑA.
 *
 * Recuperar (olvidé mi contraseña):
 *   1. POST /password/forgot {email}  → si existe, se envía un código de un solo uso (30 min).
 *      La respuesta es SIEMPRE la misma (no revela si el correo existe).
 *   2. POST /password/reset {token, newPassword} → valida el código, cambia el hash,
 *      CIERRA TODAS LAS SESIONES (revoca refresh tokens) y desbloquea la cuenta.
 *
 * Cambiar (estando logueado): exige la contraseña actual. Así, si alguien encuentra tu sesión
 * abierta, no puede quedarse con tu cuenta cambiándola.
 */
@Service
public class PasswordService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final OneTimeTokenService oneTimeTokens;
    private final RefreshTokenService refreshTokens;
    private final MailService mail;
    private final AuthProperties properties;
    private final Clock clock;

    public PasswordService(UserRepository users, PasswordEncoder passwordEncoder, PasswordPolicy passwordPolicy,
                           OneTimeTokenService oneTimeTokens, RefreshTokenService refreshTokens, MailService mail,
                           AuthProperties properties, Clock clock) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.oneTimeTokens = oneTimeTokens;
        this.refreshTokens = refreshTokens;
        this.mail = mail;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public void forgot(String email) {
        users.findByEmail(AuthService.normalizeEmail(email)).ifPresent(user -> {
            String raw = oneTimeTokens.issue(user.getId(), TokenPurpose.PASSWORD_RESET, properties.passwordResetTtl());
            mail.sendPasswordReset(user, raw);
        });
    }

    @Transactional
    public void reset(String rawToken, String newPassword) {
        UUID userId = oneTimeTokens.consume(rawToken, TokenPurpose.PASSWORD_RESET);
        User user = users.findById(userId).orElseThrow(ApiException::invalidToken);
        applyNewPassword(user, newPassword);
        // Quien recupera la contraseña por correo demostró controlar el correo: quitamos el bloqueo.
        user.unlock(Instant.now(clock));
    }

    @Transactional
    public void change(UUID userId, String currentPassword, String newPassword) {
        User user = users.findById(userId).orElseThrow(() -> ApiException.notFound("Usuario no encontrado"));
        if (!PasswordPolicy.fitsBcrypt(currentPassword) || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw ApiException.invalidCredentials();
        }
        if (PasswordPolicy.fitsBcrypt(newPassword) && passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw ApiException.badRequest("SAME_PASSWORD", "La nueva contraseña debe ser distinta a la actual");
        }
        applyNewPassword(user, newPassword);
    }

    private void applyNewPassword(User user, String newPassword) {
        passwordPolicy.validate(newPassword, user.getEmail());
        user.changePassword(passwordEncoder.encode(newPassword), Instant.now(clock));
        refreshTokens.revokeAllForUser(user.getId());
        // Cualquier enlace de recuperación pendiente deja de servir: la contraseña ya cambió.
        oneTimeTokens.invalidateAll(user.getId(), TokenPurpose.PASSWORD_RESET);
        mail.sendPasswordChanged(user);
    }
}
