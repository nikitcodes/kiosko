package pe.kiosko.inventory.messaging;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxRepository extends JpaRepository<OutboxEvent, Long> {

    /**
     * SQL NATIVO (nativeQuery = true): usamos una característica propia de PostgreSQL.
     * - FOR UPDATE: bloquea las filas leídas hasta el fin de la transacción.
     * - SKIP LOCKED: si otra instancia del servicio ya bloqueó una fila, la salta en vez de esperar.
     * Resultado: con 2 o más instancias corriendo, cada fila la publica UNA sola de ellas.
     */
    @Query(value = """
            SELECT * FROM outbox_events
            WHERE published_at IS NULL
            ORDER BY id
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OutboxEvent> lockNextBatch(@Param("limit") int limit);
}
