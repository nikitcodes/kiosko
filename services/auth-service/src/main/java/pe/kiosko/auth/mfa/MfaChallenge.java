package pe.kiosko.auth.mfa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * RETO DE SEGUNDO FACTOR → tabla mfa_challenges.
 *
 * Se crea cuando la contraseña es correcta pero el usuario tiene 2FA. El cliente recibe un
 * "mfaToken" (opaco, 5 minutos) que demuestra que YA pasó el paso 1. Con él + el código de
 * 6 dígitos completa el login. Límite de intentos para que no se pueda probar los 1.000.000 de códigos.
 */
@Entity
@Table(name = "mfa_challenges")
public class MfaChallenge {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected MfaChallenge() {
    }

    public MfaChallenge(UUID userId, String tokenHash, Instant expiresAt, Instant now) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
        this.createdAt = now;
    }

    public boolean isUsable(Instant now, int maxAttempts) {
        return usedAt == null && expiresAt.isAfter(now) && attempts < maxAttempts;
    }

    public void registerFailedAttempt() {
        attempts++;
    }

    public void markUsed(Instant now) {
        usedAt = now;
    }

    public UUID getUserId() {
        return userId;
    }
}
