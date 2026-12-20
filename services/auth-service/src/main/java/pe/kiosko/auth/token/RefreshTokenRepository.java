package pe.kiosko.auth.token;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Acceso a refresh_tokens.
 *
 * - @Lock(PESSIMISTIC_WRITE) genera "SELECT ... FOR UPDATE": bloquea la fila hasta que termine la
 *   transacción. Si dos peticiones intentan refrescar con el MISMO token a la vez, la segunda espera
 *   y luego ve que ya está revocado (en vez de que ambas obtengan tokens nuevos).
 * - @Query con JPQL: consultas sobre ENTIDADES (RefreshToken, t.familyId), no sobre tablas.
 * - @Modifying: indica que la consulta es UPDATE/DELETE y no SELECT.
 */
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    @Modifying
    @Query("update RefreshToken t set t.revokedAt = :now where t.familyId = :familyId and t.revokedAt is null")
    int revokeFamily(@Param("familyId") UUID familyId, @Param("now") Instant now);

    @Modifying
    @Query("update RefreshToken t set t.revokedAt = :now where t.userId = :userId and t.revokedAt is null")
    int revokeAllForUser(@Param("userId") UUID userId, @Param("now") Instant now);

    @Modifying
    @Query("delete from RefreshToken t where t.expiresAt < :before")
    int deleteExpiredBefore(@Param("before") Instant before);
}
