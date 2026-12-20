package pe.kiosko.auth.mfa;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pe.kiosko.auth.auth.CurrentUser;
import pe.kiosko.auth.mfa.MfaDtos.DisableTotpRequest;
import pe.kiosko.auth.mfa.MfaDtos.EnableTotpRequest;
import pe.kiosko.auth.mfa.MfaDtos.RecoveryCodesResponse;
import pe.kiosko.auth.mfa.MfaDtos.TotpSetupResponse;

/**
 * POST /api/auth/2fa/setup    → secreto + otpauth URI
 * POST /api/auth/2fa/enable   → { password, code } → códigos de recuperación
 * POST /api/auth/2fa/disable  → { password, code }
 * Los tres requieren JWT (ver SecurityConfig: anyRequest().authenticated()).
 */
@RestController
@RequestMapping("/api/auth/2fa")
public class MfaController {

    private final MfaService service;

    public MfaController(MfaService service) {
        this.service = service;
    }

    @PostMapping("/setup")
    public TotpSetupResponse setup(@AuthenticationPrincipal Jwt jwt) {
        return service.setup(CurrentUser.id(jwt));
    }

    @PostMapping("/enable")
    public RecoveryCodesResponse enable(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody EnableTotpRequest request) {
        return service.enable(CurrentUser.id(jwt), request.password(), request.code());
    }

    @PostMapping("/disable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disable(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody DisableTotpRequest request) {
        service.disable(CurrentUser.id(jwt), request.password(), request.code());
    }
}
