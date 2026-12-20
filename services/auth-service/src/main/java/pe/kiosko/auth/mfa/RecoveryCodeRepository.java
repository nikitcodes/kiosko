package pe.kiosko.auth.mfa;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RecoveryCodeRepository extends JpaRepository<RecoveryCode, UUID> {

    /** "findFirstBy...AndUsedAtIsNull" → SELECT ... WHERE user_id=? AND code_hash=? AND used_at IS NULL LIMIT 1 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<RecoveryCode> findFirstByUserIdAndCodeHashAndUsedAtIsNull(UUID userId, String codeHash);

    @Modifying
    @Query("delete from RecoveryCode r where r.userId = :userId")
    int deleteAllForUser(@Param("userId") UUID userId);
}
