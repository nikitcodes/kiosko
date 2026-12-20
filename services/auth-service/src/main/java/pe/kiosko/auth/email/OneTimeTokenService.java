package pe.kiosko.auth.email;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.kiosko.auth.common.ApiException;
import pe.kiosko.auth.common.SecureTokens;

/**
 * Emite y consume tokens de un solo uso (verificación de correo y recuperación de contraseña).
 */
@Service
public class OneTimeTokenService {

    private final OneTimeTokenRepository repository;
    private final Clock clock;

    public OneTimeTokenService(OneTimeTokenRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** @return el token en claro, para ponerlo en el correo. En la BD queda solo su hash. */
    @Transactional
    public String issue(UUID userId, TokenPurpose purpose, Duration ttl) {
        Instant now = Instant.now(clock);
        repository.invalidateActive(userId, purpose, now);
        String raw = SecureTokens.generate();
        repository.save(new OneTimeToken(userId, purpose, SecureTokens.sha256Hex(raw), now.plus(ttl), now));
        return raw;
    }

    /** Invalida todos los tokens activos de ese tipo (por ejemplo, al cambiar la contraseña). */
    @Transactional
    public void invalidateAll(UUID userId, TokenPurpose purpose) {
        repository.invalidateActive(userId, purpose, Instant.now(clock));
    }

    /** Valida y "quema" el token. @return el id del usuario dueño del token. */
    @Transactional
    public UUID consume(String rawToken, TokenPurpose purpose) {
        Instant now = Instant.now(clock);
        OneTimeToken token = repository.findByTokenHashAndPurpose(SecureTokens.sha256Hex(rawToken), purpose)
                .filter(t -> t.isUsable(now))
                .orElseThrow(ApiException::invalidToken);
        token.markUsed(now);
        return token.getUserId();
    }
}
