package pe.kiosko.auth.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * ENTIDAD USUARIO → tabla "users" de auth_db.
 *
 * Sintaxis JPA:
 *  - @Entity: esta clase representa una tabla; cada objeto es una fila.
 *  - @Table(name = "users"): nombre exacto de la tabla (creada por Flyway en V1__auth_schema.sql).
 *  - @Id: la clave primaria. Generamos el UUID nosotros en el constructor (no la BD).
 *  - @Column: mapea un atributo a una columna. Hibernate convierte camelCase → snake_case
 *    (passwordHash → password_hash) automáticamente; name= lo deja explícito.
 *
 * Diseño: la entidad NO tiene setters públicos para todo. Expone MÉTODOS DE NEGOCIO
 * (registerFailedLogin, verifyEmail, enableTotp...) que mantienen las reglas en un solo lugar.
 * Es la idea de "modelo de dominio rico" frente a un simple saco de getters/setters.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "full_name", nullable = false, length = 120)
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified;

    @Column(name = "failed_login_attempts", nullable = false)
    private int failedLoginAttempts;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "totp_secret_encrypted")
    private String totpSecretEncrypted;

    @Column(name = "totp_enabled", nullable = false)
    private boolean totpEnabled;

    @Column(name = "totp_last_used_step")
    private Long totpLastUsedStep;

    @Column(name = "password_changed_at", nullable = false)
    private Instant passwordChangedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** JPA exige un constructor sin argumentos (lo usa para crear objetos al leer de la BD). */
    protected User() {
    }

    public User(String email, String passwordHash, String fullName, Role role, Instant now) {
        this.id = UUID.randomUUID();
        this.email = email;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.role = role;
        this.enabled = true;
        this.emailVerified = false;
        this.failedLoginAttempts = 0;
        this.passwordChangedAt = now;
        this.createdAt = now;
        this.updatedAt = now;
    }

    // ============================== BLOQUEO POR INTENTOS FALLIDOS ==============================

    /** ¿Está bloqueado AHORA? El bloqueo vence solo cuando pasa locked_until. */
    public boolean isLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /**
     * Suma un intento fallido; al llegar al máximo, bloquea durante lockDuration y reinicia el contador.
     * @return true si este intento provocó el bloqueo.
     */
    public boolean registerFailedLogin(int maxAttempts, Duration lockDuration, Instant now) {
        failedLoginAttempts++;
        updatedAt = now;
        if (failedLoginAttempts >= maxAttempts) {
            lockedUntil = now.plus(lockDuration);
            failedLoginAttempts = 0;
            return true;
        }
        return false;
    }

    public void registerSuccessfulLogin(Instant now) {
        failedLoginAttempts = 0;
        lockedUntil = null;
        updatedAt = now;
    }

    public void unlock(Instant now) {
        registerSuccessfulLogin(now);
    }

    // ===================================== CONTRASEÑA / CORREO =================================

    public void changePassword(String newHash, Instant now) {
        this.passwordHash = newHash;
        this.passwordChangedAt = now;
        this.updatedAt = now;
    }

    /** Mismo password, hash nuevo (algoritmo o costo actualizado). No cuenta como "cambio de contraseña". */
    public void rehashPassword(String newHash, Instant now) {
        this.passwordHash = newHash;
        this.updatedAt = now;
    }

    public void verifyEmail(Instant now) {
        this.emailVerified = true;
        this.updatedAt = now;
    }

    // ============================================ 2FA ==========================================

    /** Guarda un secreto nuevo (cifrado) pero aún NO activa el 2FA: falta confirmar con un código. */
    public void startTotpEnrollment(String encryptedSecret, Instant now) {
        this.totpSecretEncrypted = encryptedSecret;
        this.totpEnabled = false;
        this.totpLastUsedStep = null;
        this.updatedAt = now;
    }

    public void enableTotp(long usedStep, Instant now) {
        this.totpEnabled = true;
        this.totpLastUsedStep = usedStep;
        this.updatedAt = now;
    }

    public void disableTotp(Instant now) {
        this.totpEnabled = false;
        this.totpSecretEncrypted = null;
        this.totpLastUsedStep = null;
        this.updatedAt = now;
    }

    /** Recuerda el último "paso de tiempo" usado para que un código interceptado no se pueda reusar. */
    public void markTotpStepUsed(long step, Instant now) {
        this.totpLastUsedStep = step;
        this.updatedAt = now;
    }

    // ========================================= getters =========================================

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getFullName() {
        return fullName;
    }

    public Role getRole() {
        return role;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isEmailVerified() {
        return emailVerified;
    }

    public int getFailedLoginAttempts() {
        return failedLoginAttempts;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public String getTotpSecretEncrypted() {
        return totpSecretEncrypted;
    }

    public boolean isTotpEnabled() {
        return totpEnabled;
    }

    public Long getTotpLastUsedStep() {
        return totpLastUsedStep;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
