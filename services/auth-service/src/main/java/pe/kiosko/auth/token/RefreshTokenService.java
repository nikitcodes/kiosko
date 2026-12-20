package pe.kiosko.auth.token;

import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.kiosko.auth.common.ApiException;
import pe.kiosko.auth.common.ClientInfo;
import pe.kiosko.auth.common.SecureTokens;
import pe.kiosko.auth.config.AuthProperties;

/**
 * CICLO DE VIDA DE LOS REFRESH TOKENS: crear, rotar, revocar.
 */
@Service
public class RefreshTokenService {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);

    private final RefreshTokenRepository repository;
    private final AuthProperties properties;
    private final Clock clock;

    public RefreshTokenService(RefreshTokenRepository repository, AuthProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    /** Login nuevo = familia nueva. Devuelve el token EN CLARO (es la única vez que existe así). */
    @Transactional
    public String createForNewSession(UUID userId, List<String> amr, ClientInfo client) {
        return create(userId, UUID.randomUUID(), String.join(",", amr), client).rawToken();
    }

    /**
     * Canjea un refresh token por uno nuevo (rotación).
     *
     * noRollbackFor = ApiException.class: si detectamos REUSO revocamos la familia y LUEGO lanzamos
     * la excepción. Sin esta opción, la excepción haría rollback de la transacción y la revocación
     * se desharía (¡el ataque seguiría funcionando!). Es un detalle sutil y muy importante.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public Rotation rotate(String rawToken, ClientInfo client) {
        Instant now = Instant.now(clock);
        RefreshToken current = repository.findByTokenHash(SecureTokens.sha256Hex(rawToken))
                .orElseThrow(ApiException::invalidToken);

        if (current.isRevoked()) {
            int revoked = repository.revokeFamily(current.getFamilyId(), now);
            log.warn("Reuso de refresh token detectado (familia {}, usuario {}): {} tokens revocados",
                    current.getFamilyId(), current.getUserId(), revoked);
            throw ApiException.invalidToken();
        }
        if (current.isExpired(now)) {
            throw ApiException.invalidToken();
        }

        Created next = create(current.getUserId(), current.getFamilyId(), current.getAuthMethods(), client);
        current.revoke(now, next.entity().getId());
        // No hace falta repository.save(current): la entidad está "gestionada" por JPA dentro de la
        // transacción, y Hibernate detecta el cambio y hace el UPDATE al hacer commit ("dirty checking").
        return new Rotation(current.getUserId(), next.rawToken(),
                Arrays.asList(current.getAuthMethods().split(",")));
    }

    /** Logout de esta sesión: revoca la familia del token presentado. Si no existe, no hace nada. */
    @Transactional
    public void revokeSession(String rawToken) {
        repository.findByTokenHash(SecureTokens.sha256Hex(rawToken))
                .ifPresent(token -> repository.revokeFamily(token.getFamilyId(), Instant.now(clock)));
    }

    /** Logout global: tras cambiar la contraseña o desde "cerrar sesión en todos los dispositivos". */
    @Transactional
    public void revokeAllForUser(UUID userId) {
        repository.revokeAllForUser(userId, Instant.now(clock));
    }

    public long refreshTtlSeconds() {
        return properties.refreshTokenTtl().toSeconds();
    }

    private Created create(UUID userId, UUID familyId, String authMethods, ClientInfo client) {
        Instant now = Instant.now(clock);
        String raw = SecureTokens.generate();
        RefreshToken entity = new RefreshToken(userId, familyId, authMethods, SecureTokens.sha256Hex(raw),
                now.plus(properties.refreshTokenTtl()), now, client);
        repository.save(entity);
        return new Created(raw, entity);
    }

    private record Created(String rawToken, RefreshToken entity) {
    }

    /** Resultado de rotar: a quién pertenece, el refresh token nuevo en claro y el amr original. */
    public record Rotation(UUID userId, String newRawToken, List<String> amr) {
    }
}
