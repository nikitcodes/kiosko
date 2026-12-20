package pe.kiosko.auth.password;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;
import pe.kiosko.auth.common.ApiException;

/**
 * REGLAS PARA UNA CONTRASEÑA ACEPTABLE (basadas en NIST SP 800-63B, la guía de EE.UU. para identidad digital).
 *
 * Lo que dice la guía moderna (y aplicamos):
 *   - Longitud mínima generosa (aquí 10). La LONGITUD importa más que los símbolos.
 *   - Máximo alto (128): permitir frases largas ("mi gato come pan los domingos").
 *   - Rechazar contraseñas comunes o derivadas del propio correo.
 * Lo que la guía dice que NO hagas: obligar a "1 mayúscula + 1 símbolo" o forzar cambios cada 90 días;
 * eso lleva a contraseñas tipo "Password1!" que son fáciles de adivinar.
 *
 * En un sistema real además se consulta la base de "Have I Been Pwned" (contraseñas filtradas).
 *
 * LÍMITE DE BCRYPT: BCrypt solo usa los primeros 72 BYTES de la contraseña (no caracteres: "ñ" o
 * "á" ocupan 2 bytes en UTF-8). Spring Security rechaza las más largas. Por eso el máximo real es
 * 72 bytes y {@link #fitsBcrypt} se usa antes de cada passwordEncoder.matches().
 */
@Component
public class PasswordPolicy {

    private static final int MIN_LENGTH = 10;
    private static final int MAX_BCRYPT_BYTES = 72;
    private static final Set<String> COMMON = Set.of(
            "1234567890", "12345678910", "0123456789", "password123", "password1234", "contraseña",
            "contrasena123", "qwertyuiop", "qwerty12345", "asdfghjklñ", "iloveyou123", "admin12345",
            "administrador", "kiosko12345", "passw0rd123", "abcdefghij", "1111111111", "peru123456");

    public void validate(String password, String email) {
        if (password == null || password.length() < MIN_LENGTH) {
            throw ApiException.badRequest("WEAK_PASSWORD",
                    "La contraseña debe tener al menos " + MIN_LENGTH + " caracteres");
        }
        if (!fitsBcrypt(password)) {
            throw ApiException.badRequest("WEAK_PASSWORD",
                    "La contraseña puede tener como máximo " + MAX_BCRYPT_BYTES + " bytes (≈72 letras sin tildes)");
        }
        String lower = password.toLowerCase(Locale.ROOT);
        if (COMMON.contains(lower)) {
            throw ApiException.badRequest("WEAK_PASSWORD", "Esa contraseña es demasiado común");
        }
        if (lower.chars().distinct().count() < 4) {
            throw ApiException.badRequest("WEAK_PASSWORD", "La contraseña es demasiado repetitiva");
        }
        if (email != null) {
            String localPart = email.toLowerCase(Locale.ROOT).split("@")[0];
            if (localPart.length() >= 4 && lower.contains(localPart)) {
                throw ApiException.badRequest("WEAK_PASSWORD", "La contraseña no debe contener tu correo");
            }
        }
    }

    /** ¿La contraseña cabe en BCrypt? Usar antes de passwordEncoder.matches() con datos del cliente. */
    public static boolean fitsBcrypt(String raw) {
        return raw != null && raw.getBytes(StandardCharsets.UTF_8).length <= MAX_BCRYPT_BYTES;
    }
}
