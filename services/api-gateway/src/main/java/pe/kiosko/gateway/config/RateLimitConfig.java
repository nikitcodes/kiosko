package pe.kiosko.gateway.config;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

/**
 * LIMITADOR DE PETICIONES (rate limiting) para las rutas sensibles (login, registro, recuperar...).
 *
 * El filtro RequestRateLimiter usa el algoritmo "token bucket" (cubeta de fichas) guardado en Redis:
 *   - Cada IP tiene una cubeta con capacidad burstCapacity.
 *   - Cada petición gasta requestedTokens fichas; si no alcanzan → 429 Too Many Requests.
 *   - La cubeta se rellena replenishRate fichas por segundo.
 * Con replenishRate=1, burstCapacity=60, requestedTokens=6 (ver application.yml):
 *   ráfaga máxima = 60/6 = 10 peticiones seguidas, luego 1 petición cada 6 s (10 por minuto).
 *
 * Esto complementa el bloqueo de cuenta: el bloqueo protege UNA cuenta de muchos intentos; el
 * rate limit protege al sistema de UNA IP que prueba contra muchas cuentas.
 *
 * KeyResolver = "¿a quién le cobro la ficha?". Aquí, a la IP del cliente. Mono = valor reactivo
 * (un "futuro" de 0 o 1 elemento): en WebFlux casi todo devuelve Mono o Flux.
 */
@Configuration
public class RateLimitConfig {

    @Bean
    public KeyResolver clientIpKeyResolver() {
        // flatMap + justOrEmpty: getAddress() puede ser null y en Reactor un map() NO puede devolver null.
        return exchange -> Mono.justOrEmpty(exchange.getRequest().getRemoteAddress())
                .flatMap(socket -> Mono.justOrEmpty(socket.getAddress()))
                .map(address -> address.getHostAddress())
                .defaultIfEmpty("unknown");
    }
}
