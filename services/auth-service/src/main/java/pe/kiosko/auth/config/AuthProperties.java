package pe.kiosko.auth.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * CONFIGURACIÓN TIPADA DEL SERVICIO (todo lo que está bajo "kiosko.auth" en application.yml).
 *
 * En vez de leer propiedades sueltas con @Value("${...}"), Spring "enlaza" el bloque YAML a este
 * record. Los nombres en YAML con guiones (access-token-ttl) se mapean a camelCase (accessTokenTtl)
 * y "15m" se convierte solo a un {@link Duration}. Cualquier clase que necesite estos valores
 * los recibe por el constructor (inyección de dependencias).
 */
@ConfigurationProperties(prefix = "kiosko.auth")
public record AuthProperties(
        String issuer,
        String audience,
        Duration accessTokenTtl,
        Duration refreshTokenTtl,
        Duration mfaChallengeTtl,
        Duration emailVerificationTtl,
        Duration passwordResetTtl,
        int maxFailedLogins,
        Duration lockoutDuration,
        int maxMfaAttempts,
        String keysDirectory,
        String totpEncryptionKey,
        String publicBaseUrl,
        String mailFrom,
        Admin admin) {

    /** Credenciales del administrador inicial (opcionales, vienen del .env). */
    public record Admin(String email, String password) {
    }
}
