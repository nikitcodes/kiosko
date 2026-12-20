package pe.kiosko.inventory.messaging;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * "CARTERO" DE LA OUTBOX: cada 500 ms toma hasta 50 eventos pendientes y los publica en Kafka.
 *
 * Garantía: AL MENOS UNA VEZ (at-least-once). Si Kafka confirma el envío pero el servicio muere
 * antes de marcar la fila como publicada, en el siguiente ciclo se reenvía → puede haber DUPLICADOS.
 * Por eso los consumidores son IDEMPOTENTES (ver ProcessedEventGuard): procesar 2 veces = procesar 1.
 *
 * kafka.send(...) es asíncrono y devuelve un CompletableFuture; .get(10, SECONDS) espera la
 * confirmación (ACK) del broker. Solo con ACK marcamos la fila.
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final int BATCH_SIZE = 50;

    private final OutboxRepository repository;
    private final KafkaTemplate<String, String> kafka;
    private final Clock clock;

    public OutboxRelay(OutboxRepository repository, KafkaTemplate<String, String> kafka, Clock clock) {
        this.repository = repository;
        this.kafka = kafka;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 500)
    @Transactional
    public void publishPending() {
        List<OutboxEvent> batch = repository.lockNextBatch(BATCH_SIZE);
        for (OutboxEvent event : batch) {
            try {
                kafka.send(event.getTopic(), event.getAggregateId(), event.getPayload()).get(10, TimeUnit.SECONDS);
                event.markPublished(Instant.now(clock));
                log.debug("Publicado {} en {}", event.getEventId(), event.getTopic());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                // Kafka caído o lento: paramos este lote. Lo ya publicado queda marcado (commit);
                // el resto se reintenta en el siguiente ciclo.
                log.warn("No se pudo publicar el evento {} en {}: {}", event.getEventId(), event.getTopic(), e.getMessage());
                break;
            }
        }
    }
}
