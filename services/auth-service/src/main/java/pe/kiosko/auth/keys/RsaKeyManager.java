package pe.kiosko.auth.keys;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.RSAKey;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import pe.kiosko.auth.config.AuthProperties;

/**
 * ADMINISTRA EL PAR DE LLAVES RSA CON EL QUE SE FIRMAN LOS JWT.
 *
 * Firma asimétrica (RS256):
 *   - LLAVE PRIVADA: solo la tiene auth-service. Sirve para FIRMAR tokens.
 *   - LLAVE PÚBLICA: la publica en /.well-known/jwks.json. Los demás servicios la descargan
 *     y con ella VERIFICAN que el token es auténtico, pero NO pueden crear tokens.
 * Si usáramos HS256 (secreto compartido), cualquier servicio con el secreto podría fabricar
 * tokens de administrador. Con RSA, comprometer catalog-service no permite falsificar identidades.
 *
 * Al arrancar: si existen los archivos PEM en keys-directory los lee; si no, genera un par nuevo
 * de 3072 bits y lo guarda (así los tokens siguen siendo válidos después de reiniciar).
 * En producción las llaves vendrían de un gestor de secretos (Vault, AWS KMS...), no de disco.
 *
 * @Component = Spring crea UNA instancia (singleton) al arrancar y la inyecta donde se pida.
 */
@Component
public class RsaKeyManager {

    private static final Logger log = LoggerFactory.getLogger(RsaKeyManager.class);
    private static final String PRIVATE_FILE = "jwt-private.pem";
    private static final String PUBLIC_FILE = "jwt-public.pem";

    private final RSAKey rsaJwk;

    public RsaKeyManager(AuthProperties properties) {
        KeyPair keyPair = loadOrGenerate(Path.of(properties.keysDirectory()));
        RSAPublicKey publicKey = (RSAPublicKey) keyPair.getPublic();
        RSAPrivateKey privateKey = (RSAPrivateKey) keyPair.getPrivate();
        try {
            // "kid" (key id) = huella SHA-256 de la llave pública. Va en el header de cada JWT
            // para que el verificador sepa con QUÉ llave del JWKS comprobarlo (útil al rotar llaves).
            String kid = new RSAKey.Builder(publicKey).build().computeThumbprint().toString();
            this.rsaJwk = new RSAKey.Builder(publicKey).privateKey(privateKey).keyID(kid).build();
        } catch (JOSEException e) {
            throw new IllegalStateException("No se pudo calcular el kid de la llave RSA", e);
        }
    }

    /** JWK completo (pública + privada). Solo lo usa el JwtEncoder para firmar. */
    public RSAKey signingKey() {
        return rsaJwk;
    }

    /** Solo la parte pública: es lo único que se expone en el endpoint JWKS. */
    public RSAKey publicJwk() {
        return rsaJwk.toPublicJWK();
    }

    public RSAPublicKey publicKey() {
        try {
            return rsaJwk.toRSAPublicKey();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    // ----------------------------------------------------------------- carga / generación

    private KeyPair loadOrGenerate(Path dir) {
        Path privatePath = dir.resolve(PRIVATE_FILE);
        Path publicPath = dir.resolve(PUBLIC_FILE);
        try {
            if (Files.exists(privatePath) && Files.exists(publicPath)) {
                log.info("Cargando llaves RSA desde {}", dir.toAbsolutePath());
                return read(privatePath, publicPath);
            }
            log.warn("No hay llaves RSA en {}; generando un par nuevo (solo recomendable en desarrollo)",
                    dir.toAbsolutePath());
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(3072);
            KeyPair pair = generator.generateKeyPair();
            Files.createDirectories(dir);
            // PKCS#8 = formato estándar para llaves privadas; X.509 = para llaves públicas
            writePem(privatePath, "PRIVATE KEY", pair.getPrivate().getEncoded());
            writePem(publicPath, "PUBLIC KEY", pair.getPublic().getEncoded());
            restrictPermissions(privatePath);
            return pair;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Error criptográfico con las llaves RSA", e);
        }
    }

    private static KeyPair read(Path privatePath, Path publicPath) throws IOException, GeneralSecurityException {
        KeyFactory factory = KeyFactory.getInstance("RSA");
        byte[] privateBytes = readPem(privatePath);
        byte[] publicBytes = readPem(publicPath);
        return new KeyPair(
                factory.generatePublic(new X509EncodedKeySpec(publicBytes)),
                factory.generatePrivate(new PKCS8EncodedKeySpec(privateBytes)));
    }

    /** Un archivo PEM es Base64 entre líneas "-----BEGIN ...-----" y "-----END ...-----". */
    private static byte[] readPem(Path path) throws IOException {
        String base64 = Files.readString(path, StandardCharsets.US_ASCII)
                .replaceAll("-----(BEGIN|END) [A-Z ]+-----", "")
                .replaceAll("\\s", "");
        return Base64.getDecoder().decode(base64);
    }

    private static void writePem(Path path, String type, byte[] der) throws IOException {
        String body = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(der);
        String pem = "-----BEGIN " + type + "-----\n" + body + "\n-----END " + type + "-----\n";
        Files.writeString(path, pem, StandardCharsets.US_ASCII);
    }

    /** En Linux/Mac deja la llave privada legible solo por el dueño (rw-------). En Windows no aplica. */
    private static void restrictPermissions(Path path) {
        try {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | IOException ignored) {
            // Sistema de archivos sin permisos POSIX (Windows): se omite.
        }
    }
}
