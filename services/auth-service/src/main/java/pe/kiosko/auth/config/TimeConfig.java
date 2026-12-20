package pe.kiosko.auth.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Expone un {@link Clock} como bean.
 *
 * ¿Por qué no usar Instant.now() directamente? Porque con un Clock inyectado, en los tests podemos
 * "congelar" o adelantar el tiempo (ej. probar que un token vence a los 15 minutos sin esperar).
 * Un método con @Bean dentro de una clase @Configuration le dice a Spring: "el objeto que devuelve
 * este método, guárdalo y entrégaselo a quien lo pida en su constructor".
 */
@Configuration
public class TimeConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
