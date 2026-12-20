package pe.kiosko.order.order;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.kiosko.events.OrderCancelled;
import pe.kiosko.events.OrderConfirmed;
import pe.kiosko.events.OrderCreated;
import pe.kiosko.events.Topics;
import pe.kiosko.order.catalog.ProductSnapshot;
import pe.kiosko.order.common.ApiException;
import pe.kiosko.order.common.PageResponse;
import pe.kiosko.order.messaging.OutboxWriter;
import pe.kiosko.order.order.OrderDtos.OrderResponse;
import pe.kiosko.order.order.OrderDtos.OrderSummary;

/**
 * OPERACIONES TRANSACCIONALES SOBRE PEDIDOS.
 *
 * Cada método que cambia un pedido también escribe su evento en la OUTBOX dentro de la misma
 * transacción (el patrón que garantiza que BD y Kafka nunca queden desincronizados).
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orders;
    private final OutboxWriter outbox;
    private final Clock clock;

    public OrderService(OrderRepository orders, OutboxWriter outbox, Clock clock) {
        this.orders = orders;
        this.outbox = outbox;
        this.clock = clock;
    }

    /**
     * Paso 1 de la saga. Al terminar este método (commit) quedan en order_db:
     *   - 1 fila en orders (PENDING) + N filas en order_items
     *   - 1 fila en outbox_events con el JSON de OrderCreated
     * Kafka todavía no sabe nada: OutboxRelay lo publicará en menos de un segundo.
     */
    @Transactional
    public OrderResponse create(UUID userId, String email, Map<String, Integer> quantities,
                                Map<String, ProductSnapshot> products) {
        Instant now = Instant.now(clock);
        Order order = new Order(userId, email, "PEN", now);
        quantities.forEach((sku, qty) -> {
            ProductSnapshot p = products.get(sku);
            order.addItem(sku, p.name(), p.price(), qty);
        });
        orders.save(order);

        List<OrderCreated.Item> items = order.getItems().stream()
                .map(i -> new OrderCreated.Item(i.getSku(), i.getQuantity(), i.getUnitPrice()))
                .toList();
        UUID eventId = UUID.randomUUID();
        outbox.append(Topics.ORDER_CREATED, order.getId(), eventId,
                new OrderCreated(eventId, now, order.getId(), userId, email, items, order.getTotal(), order.getCurrency()));

        log.info("Pedido {} creado (PENDING) por {} — total {}", order.getId(), userId, order.getTotal());
        return OrderResponse.from(order);
    }

    // ------------------------------------------------ reacciones a eventos (llamadas desde OrderSagaListener)

    @Transactional
    public void markStockReserved(UUID orderId) {
        findForUpdate(orderId).ifPresent(order -> {
            if (order.markStockReserved(Instant.now(clock))) {
                log.info("Pedido {} → STOCK_RESERVED", orderId);
            }
        });
    }

    /**
     * Confirma SOLO si el monto cobrado coincide con el total del pedido.
     *
     * Kafka en este proyecto no tiene autenticación: cualquiera que llegue al broker podría publicar un
     * payment.completed falso. Esta comprobación es "defensa en profundidad": un evento con otro monto
     * no confirma el pedido (en la vida real se marcaría para revisión manual y reembolso).
     */
    @Transactional
    public void confirm(UUID orderId, BigDecimal amountPaid) {
        findForUpdate(orderId).ifPresent(order -> {
            Instant now = Instant.now(clock);
            if (amountPaid == null || order.getTotal().compareTo(amountPaid) != 0) {
                log.error("Pedido {}: el pago ({}) no coincide con el total ({}). Requiere revisión manual.",
                        orderId, amountPaid, order.getTotal());
                cancel(orderId, "El monto cobrado no coincide con el total del pedido");
                return;
            }
            if (order.confirm(now)) {
                UUID eventId = UUID.randomUUID();
                outbox.append(Topics.ORDER_CONFIRMED, orderId, eventId,
                        new OrderConfirmed(eventId, now, orderId, order.getUserEmail(), order.getTotal(), order.getCurrency()));
                log.info("Pedido {} → CONFIRMED", orderId);
            }
        });
    }

    @Transactional
    public void cancel(UUID orderId, String reason) {
        findForUpdate(orderId).ifPresent(order -> {
            Instant now = Instant.now(clock);
            if (order.cancel(reason, now)) {
                UUID eventId = UUID.randomUUID();
                outbox.append(Topics.ORDER_CANCELLED, orderId, eventId,
                        new OrderCancelled(eventId, now, orderId, order.getUserEmail(), reason));
                log.info("Pedido {} → CANCELLED ({})", orderId, reason);
            }
        });
    }

    // ------------------------------------------------ consultas

    @Transactional(readOnly = true)
    public OrderResponse get(UUID orderId, UUID requesterId, boolean isAdmin) {
        Order order = orders.findWithItemsById(orderId)
                .orElseThrow(() -> ApiException.notFound("Pedido no encontrado"));
        // Control de acceso a nivel de DATO: solo el dueño (o un admin) puede verlo.
        // Respondemos 404 (no 403) para no confirmar que ese id existe.
        if (!isAdmin && !order.getUserId().equals(requesterId)) {
            throw ApiException.notFound("Pedido no encontrado");
        }
        return OrderResponse.from(order);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderSummary> listMine(UUID userId, int page, int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 50), Sort.by("createdAt").descending());
        return PageResponse.from(orders.findAllByUserId(userId, pageable), OrderSummary::from);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderSummary> listAll(int page, int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100), Sort.by("createdAt").descending());
        return PageResponse.from(orders.findAll(pageable), OrderSummary::from);
    }

    private java.util.Optional<Order> findForUpdate(UUID orderId) {
        var order = orders.findById(orderId);
        if (order.isEmpty()) {
            log.warn("Evento para un pedido inexistente {} (se ignora)", orderId);
        }
        return order;
    }
}
