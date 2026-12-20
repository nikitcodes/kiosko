package pe.kiosko.auth.common;

import org.springframework.http.HttpStatus;

/**
 * EXCEPCIÓN DE NEGOCIO QUE SE CONVIERTE EN UNA RESPUESTA HTTP.
 *
 * Cuando un servicio detecta un problema (contraseña incorrecta, token vencido...) lanza
 * ApiException con un estado HTTP y un código. {@link ApiExceptionHandler} la atrapa y responde
 * con JSON estándar (RFC 9457 "Problem Details"). Así los controllers quedan limpios.
 *
 * Los métodos "static factory" (invalidCredentials(), etc.) centralizan los mensajes: importante
 * en seguridad, porque los mensajes de error NO deben revelar si un correo existe o no.
 *
 * Extiende RuntimeException (excepción "no chequeada"): no obliga a declarar "throws" en cada método
 * y además hace que @Transactional haga rollback automáticamente (salvo que digamos lo contrario).
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    // --------- Mensajes deliberadamente genéricos (no revelan si el usuario existe) ---------

    public static ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Correo o contraseña incorrectos");
    }

    public static ApiException accountLocked() {
        return new ApiException(HttpStatus.LOCKED, "ACCOUNT_LOCKED",
                "Demasiados intentos fallidos. La cuenta está bloqueada temporalmente; intenta más tarde.");
    }

    public static ApiException accountDisabled() {
        return new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "La cuenta está deshabilitada");
    }

    public static ApiException invalidToken() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_TOKEN", "Token inválido o vencido");
    }

    public static ApiException invalidMfaCode() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_MFA_CODE", "Código de verificación incorrecto");
    }

    public static ApiException badRequest(String code, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message);
    }

    public static ApiException notFound(String message) {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", message);
    }
}
