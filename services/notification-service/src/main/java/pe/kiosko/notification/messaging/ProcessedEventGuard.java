package pe.kiosko.notification.messaging;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * GUARDIA DE IDEMPOTENCIA PARA CONSUMIDORES DE KAFKA.
 *
 * Uso dentro de un @KafkaListener transaccional:
 * <pre>
 *   if (!guard.firstTime(event.eventId(), topic)) return;   // duplicado → ignorar
 *   ...lógica de negocio...
 * </pre>
 * Como el INSERT en processed_events y la lógica de negocio están en la MISMA transacción,
 * o quedan ambos guardados o ninguno. Si dos copias del mismo mensaje llegan a la vez, la segunda
 * choca con la clave primaria, su transacción falla y al reintentarse ya ve el registro y se salta.
 */
@Component
public class ProcessedEventGuard {

    private final ProcessedEventRepository repository;
    private final Clock clock;

    public ProcessedEventGuard(ProcessedEventRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean firstTime(UUID eventId, String topic) {
        if (repository.existsById(eventId)) {
            return false;
        }
        // saveAndFlush manda el INSERT ya (no al final): si choca con la PK, falla aquí mismo.
        repository.saveAndFlush(new ProcessedEvent(eventId, topic, Instant.now(clock)));
        return true;
    }
}
