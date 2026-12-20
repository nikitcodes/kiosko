package pe.kiosko.order.order;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pe.kiosko.order.common.PageResponse;
import pe.kiosko.order.order.OrderDtos.CreateOrderRequest;
import pe.kiosko.order.order.OrderDtos.OrderResponse;
import pe.kiosko.order.order.OrderDtos.OrderSummary;

/**
 * POST /api/orders              crear pedido → 202 Accepted (el resultado final llega después)
 * GET  /api/orders              mis pedidos
 * GET  /api/orders/{id}         detalle (dueño o admin)
 * GET  /api/orders/admin/all    todos los pedidos (ADMIN)
 *
 * ¿Por qué 202 y no 201? Porque el pedido queda PENDING: la reserva de stock y el pago ocurren
 * DESPUÉS, de forma asíncrona. El cliente consulta GET /api/orders/{id} para ver el estado final
 * (esto se llama "polling"; la alternativa sería avisar por WebSocket o correo).
 */
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderPlacementService placement;
    private final OrderService orders;

    public OrderController(OrderPlacementService placement, OrderService orders) {
        this.placement = placement;
        this.orders = orders;
    }

    @PostMapping
    public ResponseEntity<OrderResponse> create(@AuthenticationPrincipal Jwt jwt,
                                                @Valid @RequestBody CreateOrderRequest request) {
        OrderResponse created = placement.place(jwt, request);
        // ResponseEntity permite controlar estado, headers (Location) y cuerpo.
        return ResponseEntity.accepted().location(URI.create("/api/orders/" + created.id())).body(created);
    }

    @GetMapping
    public PageResponse<OrderSummary> mine(@AuthenticationPrincipal Jwt jwt,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        return orders.listMine(UUID.fromString(jwt.getSubject()), page, size);
    }

    @GetMapping("/{id}")
    public OrderResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        boolean isAdmin = jwt.getClaimAsStringList("roles") != null && jwt.getClaimAsStringList("roles").contains("ADMIN");
        return orders.get(id, UUID.fromString(jwt.getSubject()), isAdmin);
    }

    @GetMapping("/admin/all")
    public PageResponse<OrderSummary> all(@RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        return orders.listAll(page, size);
    }
}
