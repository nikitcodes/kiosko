package pe.kiosko.auth.maintenance;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.kiosko.auth.email.OneTimeTokenRepository;
import pe.kiosko.auth.mfa.MfaChallengeRepository;
import pe.kiosko.auth.token.RefreshTokenRepository;

/**
 * TAREA PROGRAMADA: borra tokens vencidos hace más de 1 día para que las tablas no crezcan sin fin.
 *
 * @Scheduled(cron = "seg min hora díaMes mes díaSemana"): "0 0 3 * * *" = todos los días a las 3:00.
 * Requiere @EnableScheduling (está en AuthServiceApplication).
 */
@Component
public class TokenCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(TokenCleanupJob.class);

    private final RefreshTokenRepository refreshTokens;
    private final OneTimeTokenRepository oneTimeTokens;
    private final MfaChallengeRepository challenges;
    private final Clock clock;

    public TokenCleanupJob(RefreshTokenRepository refreshTokens, OneTimeTokenRepository oneTimeTokens,
                           MfaChallengeRepository challenges, Clock clock) {
        this.refreshTokens = refreshTokens;
        this.oneTimeTokens = oneTimeTokens;
        this.challenges = challenges;
        this.clock = clock;
    }

    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void purgeExpired() {
        Instant before = Instant.now(clock).minus(Duration.ofDays(1));
        int r = refreshTokens.deleteExpiredBefore(before);
        int o = oneTimeTokens.deleteExpiredBefore(before);
        int m = challenges.deleteExpiredBefore(before);
        log.info("Limpieza: {} refresh tokens, {} tokens de correo y {} retos MFA eliminados", r, o, m);
    }
}
