package pe.kiosko.auth.mfa;

import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.OptionalLong;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.apache.commons.codec.binary.Base32;
import org.springframework.stereotype.Component;
import pe.kiosko.auth.common.SecureTokens;

/**
 * TOTP (Time-based One-Time Password, RFC 6238): los códigos de 6 dígitos de Google Authenticator.
 * Implementado a mano (son ~40 líneas) para que veas que no hay magia.
 *
 * IDEA: el servidor y tu celular comparten un SECRETO (se lo pasas a la app escaneando un QR o
 * escribiéndolo). Ambos calculan, cada 30 segundos, el mismo código a partir de (secreto + hora).
 * Nunca viaja el secreto, solo el código, que caduca en 30 s.
 *
 * ALGORITMO, paso a paso:
 *   1. step   = segundosUnix / 30                    (el "paso de tiempo" actual)
 *   2. hmac   = HMAC-SHA1(secreto, step como 8 bytes) (20 bytes)
 *   3. offset = últimos 4 bits del hmac              (un número 0..15)
 *   4. num    = 4 bytes del hmac desde offset, quitando el bit de signo (31 bits)
 *   5. código = num % 1.000.000, rellenado con ceros a 6 dígitos
 */
@Component
public class TotpService {

    static final int DIGITS = 6;
    static final long STEP_SECONDS = 30;
    /** Aceptamos el paso anterior y el siguiente (±30 s) por si el reloj del celular está algo desfasado. */
    static final int WINDOW = 1;

    private final Clock clock;
    private final Base32 base32 = new Base32();

    public TotpService(Clock clock) {
        this.clock = clock;
    }

    /** 20 bytes aleatorios (160 bits, lo que recomienda el RFC) → 32 caracteres Base32 (A-Z, 2-7). */
    public String generateSecret() {
        return base32.encodeAsString(SecureTokens.randomBytes(20));
    }

    /**
     * URI estándar que entienden las apps de autenticación. Puedes convertirla en QR o copiar
     * el "secret" a mano en la app (opción "Ingresar clave de configuración").
     * Ej: otpauth://totp/Kiosko:ana%40mail.com?secret=JBSWY3DP...&issuer=Kiosko&digits=6&period=30
     */
    public String otpauthUri(String issuer, String accountEmail, String secret) {
        String label = encode(issuer) + ":" + encode(accountEmail);
        return "otpauth://totp/" + label + "?secret=" + secret + "&issuer=" + encode(issuer)
                + "&algorithm=SHA1&digits=" + DIGITS + "&period=" + STEP_SECONDS;
    }

    public long currentStep() {
        return clock.instant().getEpochSecond() / STEP_SECONDS;
    }

    /**
     * Verifica un código.
     * @param lastUsedStep último paso ya usado por este usuario: un código ya aceptado no se acepta
     *                     de nuevo (protección contra "replay": alguien que vio tu código por encima del hombro).
     * @return el paso que coincidió, o vacío si el código no es válido.
     */
    public OptionalLong verify(String base32Secret, String code, Long lastUsedStep) {
        if (code == null || !code.matches("\\d{" + DIGITS + "}")) {
            return OptionalLong.empty();
        }
        byte[] key = base32.decode(base32Secret);
        long now = currentStep();
        for (long step = now - WINDOW; step <= now + WINDOW; step++) {
            if (lastUsedStep != null && step <= lastUsedStep) {
                continue;
            }
            // MessageDigest.isEqual compara en tiempo constante: no revela cuántos dígitos acertaste.
            if (MessageDigest.isEqual(generateCode(key, step).getBytes(StandardCharsets.US_ASCII),
                    code.getBytes(StandardCharsets.US_ASCII))) {
                return OptionalLong.of(step);
            }
        }
        return OptionalLong.empty();
    }

    /** El corazón del RFC 6238 / RFC 4226. "static" y de paquete para poder probarlo con los vectores del RFC. */
    static String generateCode(byte[] key, long step) {
        try {
            byte[] message = ByteBuffer.allocate(8).putLong(step).array();
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(message);

            int offset = hash[hash.length - 1] & 0x0F;          // & 0x0F = quedarse con los 4 bits bajos
            int binary = ((hash[offset] & 0x7F) << 24)          // & 0x7F = quitar el bit de signo
                    | ((hash[offset + 1] & 0xFF) << 16)          // << 16 = desplazar 2 bytes a la izquierda
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);
            int otp = binary % (int) Math.pow(10, DIGITS);
            return String.format("%0" + DIGITS + "d", otp);     // %06d = 6 dígitos con ceros a la izquierda
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA1 no disponible", e);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
