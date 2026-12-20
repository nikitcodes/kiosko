package pe.kiosko.notification.messaging;

import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Convierte el texto JSON que llega de Kafka en el record del evento.
 *
 * Si el JSON está corrupto (un "poison pill"), reintentarlo nunca funcionará. Lanzamos
 * {@link InvalidEventException}, que KafkaErrorConfig marca como "no reintentable": el mensaje va
 * directo al tópico .DLT (Dead Letter Topic) para revisarlo a mano, y la cola sigue avanzando.
 */
@Component
public class EventJson {

    private final JsonMapper json;

    public EventJson(JsonMapper json) {
        this.json = json;
    }

    public <T> T read(String payload, Class<T> type) {
        try {
            return json.readValue(payload, type);
        } catch (RuntimeException e) {
            throw new InvalidEventException("Evento ilegible para " + type.getSimpleName() + ": " + e.getMessage(), e);
        }
    }

    public static class InvalidEventException extends RuntimeException {
        public InvalidEventException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
