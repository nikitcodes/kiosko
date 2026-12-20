package pe.kiosko.inventory.messaging;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * ESCRIBE UN EVENTO EN LA OUTBOX (no en Kafka).
 *
 * Propagation.MANDATORY: este método EXIGE que ya exista una transacción abierta (la del cambio de
 * negocio). Si alguien lo llama sin transacción, Spring lanza un error. Así es imposible usarlo mal:
 * el evento siempre se guarda junto con el cambio que lo provocó.
 *
 * JsonMapper (Jackson 3) convierte el record del evento a texto JSON.
 */
@Component
public class OutboxWriter {

    private final OutboxRepository repository;
    private final JsonMapper json;
    private final Clock clock;

    public OutboxWriter(OutboxRepository repository, JsonMapper json, Clock clock) {
        this.repository = repository;
        this.json = json;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void append(String topic, UUID aggregateId, UUID eventId, Object event) {
        String payload = json.writeValueAsString(event);
        repository.save(new OutboxEvent(eventId, topic, aggregateId.toString(), payload, Instant.now(clock)));
    }
}
