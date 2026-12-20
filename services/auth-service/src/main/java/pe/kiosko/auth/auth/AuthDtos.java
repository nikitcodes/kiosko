package pe.kiosko.auth.auth;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import pe.kiosko.auth.token.AccessTokenService;

/**
 * DTOs (Data Transfer Objects) del flujo de autenticación: la FORMA del JSON que entra y sale.
 *
 * Nunca devolvemos la entidad User directamente: tiene password_hash y el secreto 2FA. Los DTOs
 * definen exactamente qué datos cruzan la frontera HTTP.
 *
 * Las anotaciones de Bean Validation (@NotBlank, @Email, @Size) se evalúan cuando el controller
 * recibe el objeto con @Valid. Si fallan, Spring responde 400 sin llegar a nuestro código.
 *
 * Agrupamos records relacionados como "records anidados" dentro de una clase final: se usan como
 * AuthDtos.LoginRequest y evitan tener 10 archivos minúsculos.
 */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 10, max = 128, message = "debe tener entre 10 y 128 caracteres") String password,
            @NotBlank @Size(max = 120) String fullName) {
    }

    public record LoginRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 128) String password) {
    }

    /** Segundo paso del login con 2FA: el mfaToken del paso 1 + el código de 6 dígitos (o un código de recuperación). */
    public record MfaLoginRequest(
            @NotBlank @Size(max = 100) String mfaToken,
            @NotBlank @Size(max = 20) String code) {
    }

    public record RefreshRequest(@NotBlank @Size(max = 100) String refreshToken) {
    }

    /** Respuesta estándar con tokens (formato parecido al de OAuth2). */
    public record TokenResponse(
            String tokenType,
            String accessToken,
            long expiresIn,
            String refreshToken,
            long refreshExpiresIn) {

        public static TokenResponse of(AccessTokenService.IssuedAccessToken access, String refreshToken, long refreshTtl) {
            return new TokenResponse("Bearer", access.token(), access.expiresInSeconds(), refreshToken, refreshTtl);
        }
    }

    /**
     * Respuesta de POST /login. Dos formas posibles:
     *   sin 2FA → { "mfaRequired": false, "tokenType": "Bearer", "accessToken": "...", ... }
     *   con 2FA → { "mfaRequired": true, "mfaToken": "..." }
     * - @JsonUnwrapped: "aplana" los campos de tokens al mismo nivel del JSON.
     * - @JsonInclude(NON_NULL): no escribe los campos que son null.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record LoginResponse(
            boolean mfaRequired,
            String mfaToken,
            @JsonUnwrapped TokenResponse tokens) {

        public static LoginResponse withTokens(TokenResponse tokens) {
            return new LoginResponse(false, null, tokens);
        }

        public static LoginResponse mfaRequired(String mfaToken) {
            return new LoginResponse(true, mfaToken, null);
        }
    }

    public record MeResponse(
            UUID id,
            String email,
            String fullName,
            String role,
            boolean emailVerified,
            boolean twoFactorEnabled,
            Instant createdAt) {
    }

    public record MessageResponse(String message) {
    }
}
