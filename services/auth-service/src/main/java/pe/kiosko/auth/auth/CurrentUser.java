package pe.kiosko.auth.auth;

import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Pequeña utilidad: el id del usuario autenticado está en el claim "sub" del JWT.
 * En los controllers recibimos el token ya VALIDADO con {@code @AuthenticationPrincipal Jwt jwt}.
 */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static UUID id(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
