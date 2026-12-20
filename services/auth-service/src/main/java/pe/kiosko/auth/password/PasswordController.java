package pe.kiosko.auth.password;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pe.kiosko.auth.auth.AuthDtos.MessageResponse;
import pe.kiosko.auth.auth.CurrentUser;

/**
 * POST /api/auth/password/forgot   (público)
 * POST /api/auth/password/reset    (público, con el código del correo)
 * POST /api/auth/password/change   (requiere JWT)
 */
@RestController
@RequestMapping("/api/auth/password")
public class PasswordController {

    private final PasswordService service;

    public PasswordController(PasswordService service) {
        this.service = service;
    }

    @PostMapping("/forgot")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public MessageResponse forgot(@Valid @RequestBody ForgotRequest request) {
        service.forgot(request.email());
        return new MessageResponse("Si el correo está registrado, te enviamos un código para recuperar tu contraseña.");
    }

    @PostMapping("/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@Valid @RequestBody ResetRequest request) {
        service.reset(request.token(), request.newPassword());
    }

    @PostMapping("/change")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ChangeRequest request) {
        service.change(CurrentUser.id(jwt), request.currentPassword(), request.newPassword());
    }

    public record ForgotRequest(@NotBlank @Email @Size(max = 254) String email) {
    }

    public record ResetRequest(
            @NotBlank @Size(max = 100) String token,
            @NotBlank @Size(min = 10, max = 128) String newPassword) {
    }

    public record ChangeRequest(
            @NotBlank @Size(max = 128) String currentPassword,
            @NotBlank @Size(min = 10, max = 128) String newPassword) {
    }
}
