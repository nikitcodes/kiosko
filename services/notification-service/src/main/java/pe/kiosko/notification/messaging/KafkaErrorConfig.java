package pe.kiosko.notification.messaging;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * QUÉ HACER CUANDO UN @KafkaListener LANZA UNA EXCEPCIÓN.
 *
 * DefaultErrorHandler: reintenta el mismo mensaje 3 veces esperando 2 s entre intentos
 * (FixedBackOff(2000, 3)). Si sigue fallando, el DeadLetterPublishingRecoverer lo copia al tópico
 * "<tópico-original>.DLT" (Dead Letter Topic) y el consumidor continúa con el siguiente mensaje.
 * Sin esto, un mensaje roto bloquearía la partición para siempre.
 *
 * Spring Boot detecta este bean (tipo CommonErrorHandler) y lo conecta a todos los listeners.
 */
@Configuration
public class KafkaErrorConfig {

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template) {
        DefaultErrorHandler handler = new DefaultErrorHandler(
                new DeadLetterPublishingRecoverer(template), new FixedBackOff(2000L, 3));
        handler.addNotRetryableExceptions(EventJson.InvalidEventException.class);
        return handler;
    }
}
