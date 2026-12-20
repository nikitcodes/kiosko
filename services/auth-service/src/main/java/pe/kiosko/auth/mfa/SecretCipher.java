package pe.kiosko.auth.mfa;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import pe.kiosko.auth.common.SecureTokens;
import pe.kiosko.auth.config.AuthProperties;

/**
 * CIFRA EL SECRETO TOTP ANTES DE GUARDARLO EN LA BD (AES-256-GCM).
 *
 * ¿Por qué cifrar y no hashear? Un hash es de una vía: no se puede "deshacer". Pero para validar
 * un código TOTP necesitamos el secreto original. Así que lo CIFRAMOS con una llave que NO está en
 * la base de datos (viene de TOTP_ENCRYPTION_KEY en el .env). Si roban solo la BD, los secretos
 * son basura ilegible.
 *
 * AES-GCM es cifrado "autenticado": además de ocultar, detecta si alguien alteró el texto cifrado.
 * Formato guardado: Base64( IV de 12 bytes || texto cifrado || etiqueta de 16 bytes ).
 * El IV (vector de inicialización) debe ser ÚNICO en cada cifrado; por eso es aleatorio.
 *
 * "Associated data" (AAD): ligamos el cifrado al id del usuario. Si alguien copia el secreto
 * cifrado de un usuario a otra fila, el descifrado falla.
 */
@Component
public class SecretCipher {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;

    /** @Autowired indica a Spring cuál constructor usar cuando hay más de uno. */
    @Autowired
    public SecretCipher(AuthProperties properties) {
        this(decodeKey(properties.totpEncryptionKey()));
    }

    SecretCipher(byte[] rawKey) {
        if (rawKey.length != 32) {
            throw new IllegalStateException("TOTP_ENCRYPTION_KEY debe ser exactamente 32 bytes codificados en Base64");
        }
        this.key = new SecretKeySpec(rawKey, "AES");
    }

    public String encrypt(String plaintext, String associatedData) {
        try {
            byte[] iv = SecureTokens.randomBytes(IV_LENGTH);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(associatedData.getBytes(StandardCharsets.UTF_8));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(
                    ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo cifrar", e);
        }
    }

    public String decrypt(String encoded, String associatedData) {
        try {
            ByteBuffer buffer = ByteBuffer.wrap(Base64.getDecoder().decode(encoded));
            byte[] iv = new byte[IV_LENGTH];
            buffer.get(iv);
            byte[] encrypted = new byte[buffer.remaining()];
            buffer.get(encrypted);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(associatedData.getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo descifrar (¿llave incorrecta o dato alterado?)", e);
        }
    }

    private static byte[] decodeKey(String base64) {
        if (base64 == null || base64.isBlank()) {
            throw new IllegalStateException("Falta TOTP_ENCRYPTION_KEY (32 bytes en Base64). Revisa tu archivo .env");
        }
        return Base64.getDecoder().decode(base64.trim());
    }
}
