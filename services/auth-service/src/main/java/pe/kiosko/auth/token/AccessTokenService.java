package pe.kiosko.auth.token;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import pe.kiosko.auth.config.AuthProperties;
import pe.kiosko.auth.keys.RsaKeyManager;
import pe.kiosko.auth.user.User;

/**
 * EMITE ACCESS TOKENS (JWT firmados con RS256).
 *
 * Un JWT tiene 3 partes separadas por puntos:  HEADER.PAYLOAD.FIRMA  (cada una en Base64URL)
 *   header : {"alg":"RS256","kid":"f3Kx..."}
 *   payload: {"iss":"https://auth.kiosko.pe","sub":"<uuid>","aud":["kiosko-api"],
 *             "exp":1766200000,"iat":1766199100,"jti":"<uuid>",
 *             "email":"ana@mail.com","email_verified":true,"roles":["CUSTOMER"],"amr":["pwd"]}
 *   firma  : RSA(SHA-256(header.payload), llavePrivada)
 *
 * IMPORTANTE: el payload NO está cifrado, solo firmado. Cualquiera puede leerlo (pega uno en
 * jwt.io). Por eso nunca metemos datos sensibles (contraseñas, DNI) en un JWT. La firma solo
 * garantiza que nadie lo modificó y que lo emitimos nosotros.
 */
@Service
public class AccessTokenService {

    private final JwtEncoder encoder;
    private final RsaKeyManager keys;
    private final AuthProperties properties;
    private final Clock clock;

    public AccessTokenService(JwtEncoder encoder, RsaKeyManager keys, AuthProperties properties, Clock clock) {
        this.encoder = encoder;
        this.keys = keys;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * @param amr "Authentication Methods References": cómo se autenticó el usuario en ESTE login.
     *            ["pwd"] = solo contraseña; ["pwd","otp"] = contraseña + 2FA. Un servicio podría
     *            exigir "otp" para operaciones delicadas.
     */
    public IssuedAccessToken issue(User user, List<String> amr) {
        Instant now = Instant.now(clock);
        Instant expiresAt = now.plus(properties.accessTokenTtl());

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())                 // iss: quién lo emite
                .subject(user.getId().toString())            // sub: a quién identifica
                .audience(List.of(properties.audience()))    // aud: quién debe aceptarlo
                .issuedAt(now)                               // iat
                .expiresAt(expiresAt)                        // exp: después de esto es inválido
                .id(UUID.randomUUID().toString())            // jti: id único del token
                .claim("email", user.getEmail())
                .claim("email_verified", user.isEmailVerified())
                .claim("roles", List.of(user.getRole().name()))
                .claim("amr", amr)
                .build();

        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256)
                .keyId(keys.signingKey().getKeyID())
                .build();

        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedAccessToken(token, properties.accessTokenTtl().toSeconds());
    }

    public record IssuedAccessToken(String token, long expiresInSeconds) {
    }
}
