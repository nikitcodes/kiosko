package pe.kiosko.auth.token;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import pe.kiosko.auth.common.ClientInfo;

/**
 * ENTIDAD REFRESH TOKEN → tabla refresh_tokens.
 *
 * El access token dura 15 minutos. Para no pedir la contraseña cada 15 minutos, el cliente guarda
 * un REFRESH TOKEN (opaco, 7 días) y lo canjea en POST /api/auth/refresh por un par nuevo.
 *
 * ROTACIÓN: cada canje revoca el refresh token usado y entrega uno nuevo de la misma "familia".
 *   login → R1 ; refresh(R1) → R2 (R1 revocado) ; refresh(R2) → R3 (R2 revocado) ...
 * Si alguien presenta R1 otra vez (ya revocado), significa que el token fue copiado/robado:
 * revocamos TODA la familia y ambos (ladrón y víctima) deben volver a iniciar sesión.
 */
@Entity
@Table(name = "refresh_tokens")
public class RefreshToken {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "replaced_by")
    private UUID replacedBy;

    /** Cómo se autenticó el login que creó esta familia ("pwd" o "pwd,otp"). Se hereda al rotar. */
    @Column(name = "auth_methods", nullable = false, length = 40)
    private String authMethods;

    @Column(name = "user_agent")
    private String userAgent;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    protected RefreshToken() {
    }

    public RefreshToken(UUID userId, UUID familyId, String authMethods, String tokenHash,
                        Instant expiresAt, Instant now, ClientInfo client) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.familyId = familyId;
        this.authMethods = authMethods;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
        this.createdAt = now;
        this.userAgent = client.userAgent();
        this.ipAddress = client.ipAddress();
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    public void revoke(Instant now, UUID replacedById) {
        this.revokedAt = now;
        this.replacedBy = replacedById;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getFamilyId() {
        return familyId;
    }

    public String getAuthMethods() {
        return authMethods;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
