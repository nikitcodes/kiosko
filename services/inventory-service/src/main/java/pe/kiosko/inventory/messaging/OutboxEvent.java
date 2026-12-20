package pe.kiosko.inventory.messaging;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * FILA DE LA TABLA OUTBOX ("bandeja de salida") → tabla outbox_events.
 *
 * PATRÓN TRANSACTIONAL OUTBOX: en vez de publicar en Kafka dentro de la lógica de negocio
 * (y arriesgarnos a guardar en la BD pero NO publicar, o al revés), guardamos el evento en esta
 * tabla EN LA MISMA TRANSACCIÓN que el cambio de negocio. O se guardan ambos o ninguno.
 * Después, {@link OutboxRelay} lee las filas pendientes y las publica en Kafka.
 *
 * @GeneratedValue(IDENTITY): el id lo genera PostgreSQL (BIGSERIAL), creciente → sirve para
 * publicar en el mismo orden en que se escribieron.
 */
@Entity
@Table(name = "outbox_events")
public class OutboxEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false, unique = true)
    private UUID eventId;

    @Column(nullable = false, length = 100)
    private String topic;

    /** Se usa como KEY del mensaje Kafka: misma key → misma partición → orden garantizado por pedido. */
    @Column(name = "aggregate_id", nullable = false, length = 100)
    private String aggregateId;

    @Column(nullable = false, columnDefinition = "text")
    private String payload;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    protected OutboxEvent() {
    }

    public OutboxEvent(UUID eventId, String topic, String aggregateId, String payload, Instant now) {
        this.eventId = eventId;
        this.topic = topic;
        this.aggregateId = aggregateId;
        this.payload = payload;
        this.createdAt = now;
    }

    public void markPublished(Instant now) {
        this.publishedAt = now;
    }

    public Long getId() {
        return id;
    }

    public UUID getEventId() {
        return eventId;
    }

    public String getTopic() {
        return topic;
    }

    public String getAggregateId() {
        return aggregateId;
    }

    public String getPayload() {
        return payload;
    }
}
