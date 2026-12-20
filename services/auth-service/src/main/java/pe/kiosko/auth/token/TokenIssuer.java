package pe.kiosko.auth.token;

import java.util.List;
import org.springframework.stereotype.Service;
import pe.kiosko.auth.auth.AuthDtos.TokenResponse;
import pe.kiosko.auth.common.ClientInfo;
import pe.kiosko.auth.user.User;

/**
 * Arma la respuesta completa de un login exitoso: access token (JWT) + refresh token (opaco).
 * Lo usan el login normal (AuthService) y el login con 2FA (MfaService), así no se duplica.
 */
@Service
public class TokenIssuer {

    private final AccessTokenService accessTokens;
    private final RefreshTokenService refreshTokens;

    public TokenIssuer(AccessTokenService accessTokens, RefreshTokenService refreshTokens) {
        this.accessTokens = accessTokens;
        this.refreshTokens = refreshTokens;
    }

    public TokenResponse issueNewSession(User user, List<String> amr, ClientInfo client) {
        AccessTokenService.IssuedAccessToken access = accessTokens.issue(user, amr);
        String refresh = refreshTokens.createForNewSession(user.getId(), amr, client);
        return TokenResponse.of(access, refresh, refreshTokens.refreshTtlSeconds());
    }

    /**
     * Tras un refresh: el access token nuevo conserva el "amr" del login original (si entró con 2FA,
     * sigue constando "otp"). Los datos del usuario (roles, email_verified) se leen frescos de la BD,
     * así un cambio de rol se refleja en el siguiente refresh.
     */
    public TokenResponse issueRotated(User user, RefreshTokenService.Rotation rotation) {
        AccessTokenService.IssuedAccessToken access = accessTokens.issue(user, rotation.amr());
        return TokenResponse.of(access, rotation.newRawToken(), refreshTokens.refreshTtlSeconds());
    }
}
