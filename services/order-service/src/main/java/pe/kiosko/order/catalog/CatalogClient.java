package pe.kiosko.order.catalog;

import java.util.Collection;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import pe.kiosko.order.common.ApiException;

/**
 * CLIENTE HTTP HACIA catalog-service (comunicación SÍNCRONA: pregunto y espero la respuesta).
 *
 * Usamos llamada síncrona porque para crear el pedido NECESITAMOS el precio ahora mismo.
 *
 * - RestClient.Builder lo provee Spring Boot ya configurado (con trazas: el traceId viaja en el
 *   header "traceparent" y en Jaeger ves la llamada order → catalog dentro de la misma traza).
 * - CircuitBreakerFactory.create("catalog").run(llamada, fallback): ejecuta la llamada protegida
 *   por el circuit breaker; si falla (o el circuito está abierto) se ejecuta el fallback.
 */
@Component
public class CatalogClient {

    private static final Logger log = LoggerFactory.getLogger(CatalogClient.class);

    private final RestClient restClient;
    private final CircuitBreakerFactory<?, ?> circuitBreakers;

    public CatalogClient(RestClient.Builder builder, CircuitBreakerFactory<?, ?> circuitBreakers,
                         @Value("${kiosko.catalog.base-url}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
        this.circuitBreakers = circuitBreakers;
    }

    /** GET {catalog}/api/products/lookup?skus=A&skus=B → [ {sku, name, price, ...}, ... ] */
    public List<ProductSnapshot> findBySkus(Collection<String> skus) {
        return circuitBreakers.create("catalog").run(
                () -> restClient.get()
                        .uri(uri -> uri.path("/api/products/lookup").queryParam("skus", skus.toArray()).build())
                        .retrieve()
                        // ParameterizedTypeReference: truco para decirle a Jackson "es una List DE ProductSnapshot"
                        // (en Java los genéricos se borran en tiempo de ejecución).
                        .body(new ParameterizedTypeReference<List<ProductSnapshot>>() {
                        }),
                failure -> {
                    log.warn("catalog-service no disponible: {}", failure.toString());
                    throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "CATALOG_UNAVAILABLE",
                            "El catálogo no responde en este momento. Intenta en unos segundos.");
                });
    }
}
