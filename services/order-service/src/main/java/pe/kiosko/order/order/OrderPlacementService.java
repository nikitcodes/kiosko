package pe.kiosko.order.order;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import pe.kiosko.order.catalog.CatalogClient;
import pe.kiosko.order.catalog.ProductSnapshot;
import pe.kiosko.order.common.ApiException;
import pe.kiosko.order.order.OrderDtos.CreateOrderRequest;
import pe.kiosko.order.order.OrderDtos.ItemRequest;
import pe.kiosko.order.order.OrderDtos.OrderResponse;

/**
 * ORQUESTA LA CREACIÓN DE UN PEDIDO (SIN transacción propia, a propósito).
 *
 * ¿Por qué separarlo de OrderService?
 *  1. La llamada HTTP a catalog-service puede tardar hasta 2 s. No queremos tener una conexión a
 *     la BD abierta (dentro de una transacción) mientras esperamos a otro servicio.
 *  2. Trampa clásica de Spring: si un método de una clase llama a OTRO método @Transactional de la
 *     MISMA clase, la transacción NO se aplica (la llamada no pasa por el proxy de Spring).
 *     Al estar en otro bean, orderService.create(...) sí pasa por el proxy.
 */
@Service
public class OrderPlacementService {

    private final CatalogClient catalog;
    private final OrderService orderService;

    public OrderPlacementService(CatalogClient catalog, OrderService orderService) {
        this.catalog = catalog;
        this.orderService = orderService;
    }

    public OrderResponse place(Jwt jwt, CreateOrderRequest request) {
        // 1. Regla de negocio que depende de la identidad: solo correos verificados pueden comprar.
        if (!Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified"))) {
            throw ApiException.forbidden("EMAIL_NOT_VERIFIED",
                    "Verifica tu correo antes de comprar (y vuelve a iniciar sesión o haz refresh).");
        }
        UUID userId = UUID.fromString(jwt.getSubject());
        String email = jwt.getClaimAsString("email");

        // 2. Juntamos SKUs repetidos: [{A,1},{A,2}] → {A:3}. LinkedHashMap conserva el orden.
        Map<String, Integer> quantities = new LinkedHashMap<>();
        for (ItemRequest item : request.items()) {
            quantities.merge(item.sku(), item.quantity(), Integer::sum);
        }

        // 3. Llamada SÍNCRONA a catalog-service (protegida por circuit breaker).
        List<ProductSnapshot> found = catalog.findBySkus(quantities.keySet());
        Map<String, ProductSnapshot> bySku = found.stream()
                .collect(Collectors.toMap(ProductSnapshot::sku, Function.identity()));

        // 4. Validaciones con los datos reales del catálogo.
        for (String sku : quantities.keySet()) {
            ProductSnapshot product = bySku.get(sku);
            if (product == null) {
                throw ApiException.badRequest("UNKNOWN_PRODUCT", "El producto " + sku + " no existe");
            }
            if (!product.active()) {
                throw ApiException.badRequest("PRODUCT_INACTIVE", "El producto " + sku + " no está a la venta");
            }
        }

        // 5. Ahora sí: transacción local (pedido + outbox).
        return orderService.create(userId, email, quantities, bySku);
    }
}
