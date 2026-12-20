package pe.kiosko.auth.mfa;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/** JSON de entrada/salida de los endpoints /api/auth/2fa/*. */
public final class MfaDtos {

    private MfaDtos() {
    }

    /** Respuesta de /2fa/setup: el secreto (para escribirlo a mano) y la URI otpauth (para un QR). */
    public record TotpSetupResponse(String secret, String otpauthUri) {
    }

    /** Activar el 2FA: contraseña actual (step-up) + el primer código de la app. @Pattern exige 6 dígitos. */
    public record EnableTotpRequest(
            @NotBlank @Size(max = 128) String password,
            @NotBlank @Pattern(regexp = "\\d{6}", message = "debe tener 6 dígitos") String code) {
    }

    public record DisableTotpRequest(
            @NotBlank @Size(max = 128) String password,
            @NotBlank @Size(max = 20) String code) {
    }

    /** Se muestran UNA SOLA VEZ. El usuario debe guardarlos en un lugar seguro. */
    public record RecoveryCodesResponse(List<String> recoveryCodes) {
    }
}
