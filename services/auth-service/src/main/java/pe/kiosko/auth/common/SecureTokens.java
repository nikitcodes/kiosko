package pe.kiosko.auth.common;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * UTILIDADES PARA TOKENS "OPACOS" (refresh tokens, enlaces de correo, retos MFA).
 *
 * Un token opaco es una cadena aleatoria sin significado (a diferencia del JWT, que lleva datos).
 * El patrón que usamos en todo auth-service es:
 *
 *   1. generate()  → 32 bytes aleatorios (256 bits). Se lo damos al usuario UNA vez.
 *   2. sha256Hex() → guardamos en la BD solo el HASH, nunca el token.
 *   3. Cuando el usuario lo devuelve, lo hasheamos y buscamos ese hash en la BD.
 *
 * Así, si alguien roba la base de datos, no obtiene tokens utilizables. Aquí basta SHA-256 (rápido)
 * porque el token tiene 256 bits de azar: es imposible probarlos todos. Las CONTRASEÑAS en cambio
 * usan BCrypt (lento) porque las personas eligen contraseñas adivinables.
 */
public final class SecureTokens {

    /** SecureRandom usa la fuente de entropía del sistema operativo. Nunca uses java.util.Random para esto. */
    private static final SecureRandom RANDOM = new SecureRandom();

    private SecureTokens() {
    }

    /** 32 bytes aleatorios codificados en Base64 URL-safe (sin + / =), aptos para URLs y JSON. */
    public static String generate() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static byte[] randomBytes(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    /** SHA-256 → 64 caracteres hexadecimales (lo que se guarda en las columnas *_hash). */
    public static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 siempre existe en la JVM", e);
        }
    }
}
