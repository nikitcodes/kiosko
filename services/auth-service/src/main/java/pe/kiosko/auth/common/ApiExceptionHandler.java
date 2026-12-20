package pe.kiosko.auth.common;

import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * TRADUCTOR GLOBAL DE EXCEPCIONES A RESPUESTAS HTTP.
 *
 * - @RestControllerAdvice: "consejo" que aplica a TODOS los controllers.
 * - Heredamos de {@link ResponseEntityExceptionHandler}, que ya convierte los errores típicos de
 *   Spring MVC (JSON mal formado, parámetro faltante, método HTTP no permitido...) en respuestas 4xx.
 * - Cada método @ExceptionHandler(X.class) atiende una excepción X que escapó de un controller.
 *
 * Respondemos con {@link ProblemDetail} (estándar RFC 9457), por ejemplo:
 * <pre>
 * { "type": "about:blank", "title": "Unauthorized", "status": 401,
 *   "detail": "Correo o contraseña incorrectos", "code": "INVALID_CREDENTIALS" }
 * </pre>
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ProblemDetail handleApi(ApiException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(ex.status(), ex.getMessage());
        problem.setProperty("code", ex.code());
        return problem;
    }

    /** Errores de @Valid en el cuerpo JSON: devolvemos qué campo falló y por qué. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Datos inválidos");
        problem.setProperty("code", "VALIDATION_ERROR");
        problem.setProperty("errors", errors);
        return ResponseEntity.badRequest().body(problem);
    }

    /**
     * Cualquier error no previsto: registramos el detalle en el LOG del servidor, pero al cliente
     * solo le decimos "error interno". Nunca mandes stack traces al cliente: revelan tu código.
     */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex) {
        log.error("Error no controlado", ex);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Error interno");
        problem.setProperty("code", "INTERNAL_ERROR");
        return problem;
    }
}
