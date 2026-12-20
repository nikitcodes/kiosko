package pe.kiosko.auth.config;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import pe.kiosko.auth.keys.RsaKeyManager;

/**
 * CREA LOS DOS OBJETOS CENTRALES DE LOS JWT:
 *
 *  - {@link JwtEncoder}: FIRMA tokens nuevos con la llave privada (lo usa AccessTokenService).
 *  - {@link JwtDecoder}: VERIFICA tokens entrantes con la llave pública (lo usa Spring Security
 *    para proteger /me, /2fa/setup, etc.).
 *
 * Los otros microservicios no tienen un JwtDecoder escrito a mano: Spring Boot les crea uno
 * automáticamente a partir de la propiedad "jwk-set-uri" (la URL de nuestro JWKS).
 */
@Configuration
public class JwtConfig {

    @Bean
    public JwtEncoder jwtEncoder(RsaKeyManager keys) {
        // JWKSource = "de dónde saco la llave para firmar". ImmutableJWKSet = un conjunto fijo en memoria.
        JWKSource<SecurityContext> source = new ImmutableJWKSet<>(new JWKSet(keys.signingKey()));
        return new NimbusJwtEncoder(source);
    }

    @Bean
    public JwtDecoder jwtDecoder(RsaKeyManager keys, AuthProperties properties) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(keys.publicKey()).build();
        // Validaciones además de la firma:
        //  - createDefaultWithIssuer: que no esté vencido (exp/nbf) y que "iss" sea el nuestro.
        //  - JwtClaimValidator sobre "aud": que el token sea para "kiosko-api".
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(properties.issuer()),
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
                        aud -> aud != null && aud.contains(properties.audience()))));
        return decoder;
    }
}
