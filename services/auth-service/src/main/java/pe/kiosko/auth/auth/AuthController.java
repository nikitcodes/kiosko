package pe.kiosko.auth.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pe.kiosko.auth.auth.AuthDtos.LoginRequest;
import pe.kiosko.auth.auth.AuthDtos.LoginResponse;
import pe.kiosko.auth.auth.AuthDtos.MeResponse;
import pe.kiosko.auth.auth.AuthDtos.MessageResponse;
import pe.kiosko.auth.auth.AuthDtos.MfaLoginRequest;
import pe.kiosko.auth.auth.AuthDtos.RefreshRequest;
import pe.kiosko.auth.auth.AuthDtos.RegisterRequest;
import pe.kiosko.auth.auth.AuthDtos.TokenResponse;
import pe.kiosko.auth.common.ClientInfo;
import pe.kiosko.auth.mfa.MfaService;

/**
 * ENDPOINTS HTTP DEL LOGIN.  Base: /api/auth
 *
 * Un controller solo traduce HTTP ↔ Java: recibe el JSON, llama al servicio y devuelve la respuesta.
 * La lógica vive en los servicios. Sintaxis:
 *  - @RestController: cada método devuelve datos que se convierten a JSON (con Jackson).
 *  - @RequestMapping("/api/auth"): prefijo común de las rutas.
 *  - @PostMapping("/login"): este método atiende POST /api/auth/login.
 *  - @RequestBody: convierte el JSON del cuerpo en el record. @Valid ejecuta sus validaciones.
 *  - @ResponseStatus: código HTTP de éxito (por defecto es 200).
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final MfaService mfaService;

    public AuthController(AuthService authService, MfaService mfaService) {
        this.authService = authService;
        this.mfaService = mfaService;
    }

    /** 202 Accepted: "recibido"; el resultado real llega por correo (enlace de verificación). */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public MessageResponse register(@Valid @RequestBody RegisterRequest request) {
        authService.register(request);
        return new MessageResponse("Si el correo es válido, recibirás un enlace para verificar tu cuenta.");
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        return authService.login(request, ClientInfo.from(http));
    }

    @PostMapping("/login/2fa")
    public TokenResponse loginSecondFactor(@Valid @RequestBody MfaLoginRequest request, HttpServletRequest http) {
        return mfaService.completeLogin(request.mfaToken(), request.code(), ClientInfo.from(http));
    }

    @PostMapping("/refresh")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest request, HttpServletRequest http) {
        return authService.refresh(request.refreshToken(), ClientInfo.from(http));
    }

    /** 204 No Content: éxito sin cuerpo de respuesta. */
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Valid @RequestBody RefreshRequest request) {
        authService.logout(request.refreshToken());
    }

    /** Requiere JWT. @AuthenticationPrincipal entrega el token ya validado por Spring Security. */
    @PostMapping("/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logoutAll(@AuthenticationPrincipal Jwt jwt) {
        authService.logoutAll(CurrentUser.id(jwt));
    }

    @GetMapping("/me")
    public MeResponse me(@AuthenticationPrincipal Jwt jwt) {
        return authService.me(CurrentUser.id(jwt));
    }
}
