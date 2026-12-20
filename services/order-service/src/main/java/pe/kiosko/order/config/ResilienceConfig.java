package pe.kiosko.order.config;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import java.time.Duration;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JCircuitBreakerFactory;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JConfigBuilder;
import org.springframework.cloud.client.circuitbreaker.Customizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * CIRCUIT BREAKER (cortacircuitos) para las llamadas a catalog-service.
 *
 * Funciona como el interruptor de tu casa:
 *   - CERRADO (normal): las llamadas pasan. Cuenta éxitos y fallos de las últimas 10.
 *   - Si ≥ 50% fallan → se ABRE: durante 10 s ni siquiera intenta llamar; falla al instante.
 *     Así no acumulamos hilos esperando a un servicio caído (y no lo rematamos con más tráfico).
 *   - Pasados 10 s → SEMI-ABIERTO: deja pasar unas llamadas de prueba; si salen bien, se cierra.
 * El TimeLimiter corta cualquier llamada que tarde más de 2 s (cuenta como fallo).
 */
@Configuration
public class ResilienceConfig {

    @Bean
    public Customizer<Resilience4JCircuitBreakerFactory> defaultCircuitBreakerCustomizer() {
        return factory -> factory.configureDefault(id -> new Resilience4JConfigBuilder(id)
                .timeLimiterConfig(TimeLimiterConfig.custom().timeoutDuration(Duration.ofSeconds(2)).build())
                .circuitBreakerConfig(CircuitBreakerConfig.custom()
                        .slidingWindowSize(10)
                        .minimumNumberOfCalls(5)
                        .failureRateThreshold(50)
                        .waitDurationInOpenState(Duration.ofSeconds(10))
                        .permittedNumberOfCallsInHalfOpenState(2)
                        .build())
                .build());
    }
}
