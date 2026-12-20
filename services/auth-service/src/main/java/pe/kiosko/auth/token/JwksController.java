package pe.kiosko.auth.token;

import com.nimbusds.jose.jwk.JWKSet;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import pe.kiosko.auth.keys.RsaKeyManager;

/**
 * ENDPOINT JWKS (JSON Web Key Set): publica la LLAVE PÚBLICA en formato estándar.
 *
 * GET /.well-known/jwks.json →
 * <pre>
 * { "keys": [ { "kty": "RSA", "kid": "f3Kx...", "n": "uE5n...", "e": "AQAB" } ] }
 * </pre>
 * "n" y "e" son los dos números que forman una llave pública RSA. Los demás microservicios
 * (gateway, catalog, order...) descargan esto una vez, lo guardan en caché y con eso validan
 * cada JWT SIN llamar a auth-service en cada petición. Por eso el login no es un cuello de botella.
 */
@RestController
public class JwksController {

    private final RsaKeyManager keys;

    public JwksController(RsaKeyManager keys) {
        this.keys = keys;
    }

    @GetMapping("/.well-known/jwks.json")
    public Map<String, Object> jwks() {
        return new JWKSet(keys.publicJwk()).toJSONObject();
    }
}
