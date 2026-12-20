package pe.kiosko.auth.email;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OneTimeTokenRepository extends JpaRepository<OneTimeToken, UUID> {

    /** FOR UPDATE: dos clics simultáneos en el mismo enlace no pueden consumir el token dos veces. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<OneTimeToken> findByTokenHashAndPurpose(String tokenHash, TokenPurpose purpose);

    /** Al emitir un token nuevo, invalida los anteriores del mismo tipo (solo el último enlace sirve). */
    @Modifying
    @Query("update OneTimeToken t set t.usedAt = :now where t.userId = :userId and t.purpose = :purpose and t.usedAt is null")
    int invalidateActive(@Param("userId") UUID userId, @Param("purpose") TokenPurpose purpose, @Param("now") Instant now);

    @Modifying
    @Query("delete from OneTimeToken t where t.expiresAt < :before")
    int deleteExpiredBefore(@Param("before") Instant before);
}
