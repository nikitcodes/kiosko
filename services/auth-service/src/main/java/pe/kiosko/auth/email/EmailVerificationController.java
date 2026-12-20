package pe.kiosko.auth.email;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pe.kiosko.auth.auth.AuthDtos.MessageResponse;

/**
 * GET  /api/auth/verify-email?token=...   (el enlace del correo)
 * POST /api/auth/verify-email/resend      { "email": "..." }
 *
 * @RequestParam lee un parámetro de la URL (?token=...). Spring valida también las anotaciones
 * puestas en parámetros (@NotBlank, @Size) y responde 400 si fallan.
 */
@RestController
@RequestMapping("/api/auth/verify-email")
public class EmailVerificationController {

    private final EmailVerificationService service;

    public EmailVerificationController(EmailVerificationService service) {
        this.service = service;
    }

    @GetMapping
    public MessageResponse verify(@RequestParam @NotBlank @Size(max = 100) String token) {
        service.verify(token);
        return new MessageResponse("Correo verificado. Inicia sesión (o haz refresh) para obtener un token actualizado.");
    }

    @PostMapping("/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public MessageResponse resend(@Valid @RequestBody EmailRequest request) {
        service.resend(request.email());
        return new MessageResponse("Si la cuenta existe y no está verificada, enviamos un nuevo enlace.");
    }

    public record EmailRequest(@NotBlank @Email @Size(max = 254) String email) {
    }
}
