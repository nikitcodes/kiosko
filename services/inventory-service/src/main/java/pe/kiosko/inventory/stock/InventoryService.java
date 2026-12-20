package pe.kiosko.inventory.stock;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.kiosko.events.OrderCreated;
import pe.kiosko.events.StockRejected;
import pe.kiosko.events.StockReserved;
import pe.kiosko.events.Topics;
import pe.kiosko.inventory.common.ApiException;
import pe.kiosko.inventory.messaging.OutboxWriter;

/**
 * LÓGICA DE INVENTARIO: reservar, confirmar y liberar (compensación).
 */
@Service
public class InventoryService {

    private static final Logger log = LoggerFactory.getLogger(InventoryService.class);

    private final StockItemRepository stock;
    private final ReservationRepository reservations;
    private final OutboxWriter outbox;
    private final Clock clock;

    public InventoryService(StockItemRepository stock, ReservationRepository reservations, OutboxWriter outbox, Clock clock) {
        this.stock = stock;
        this.reservations = reservations;
        this.outbox = outbox;
        this.clock = clock;
    }

    /**
     * Paso 2 de la saga: intenta reservar TODO el pedido. Es "todo o nada":
     * si falta stock de un solo producto, no se reserva ninguno y se publica stock.rejected.
     */
    @Transactional
    public void reserve(OrderCreated order) {
        if (reservations.existsByOrderId(order.orderId())) {
            return; // ya reservado antes (segunda línea de defensa de idempotencia)
        }
        Instant now = Instant.now(clock);
        // TreeMap = mapa ORDENADO por SKU (coherente con el ORDER BY del bloqueo)
        Map<String, Integer> wanted = new TreeMap<>();
        order.items().forEach(i -> wanted.merge(i.sku(), i.quantity(), Integer::sum));

        Map<String, StockItem> locked = stock.lockBySkus(wanted.keySet()).stream()
                .collect(Collectors.toMap(StockItem::getSku, Function.identity()));

        for (Map.Entry<String, Integer> entry : wanted.entrySet()) {
            StockItem item = locked.get(entry.getKey());
            if (item == null || !item.canReserve(entry.getValue())) {
                String reason = "Stock insuficiente para " + entry.getKey();
                UUID eventId = UUID.randomUUID();
                outbox.append(Topics.STOCK_REJECTED, order.orderId(), eventId,
                        new StockRejected(eventId, now, order.orderId(), reason));
                log.info("Pedido {}: {}", order.orderId(), reason);
                return;
            }
        }

        wanted.forEach((sku, qty) -> {
            locked.get(sku).reserve(qty, now);
            reservations.save(new Reservation(order.orderId(), sku, qty, now));
        });
        UUID eventId = UUID.randomUUID();
        outbox.append(Topics.STOCK_RESERVED, order.orderId(), eventId,
                new StockReserved(eventId, now, order.orderId(), order.userId(), order.total(), order.currency()));
        log.info("Pedido {}: stock reservado ({} productos)", order.orderId(), wanted.size());
    }

    /** Pago exitoso: lo reservado se descuenta definitivamente. */
    @Transactional
    public void commit(UUID orderId) {
        apply(orderId, (item, r, now) -> {
            item.commit(r.getQuantity(), now);
            r.markCommitted(now);
        });
    }

    /** COMPENSACIÓN: el pago falló, devolvemos las unidades a "available". */
    @Transactional
    public void release(UUID orderId) {
        apply(orderId, (item, r, now) -> {
            item.release(r.getQuantity(), now);
            r.markReleased(now);
        });
        log.info("Pedido {}: reserva liberada (compensación)", orderId);
    }

    @Transactional(readOnly = true)
    public StockView get(String sku) {
        return stock.findById(sku).map(StockView::from)
                .orElseThrow(() -> ApiException.notFound("No hay stock registrado para " + sku));
    }

    @Transactional
    public StockView restock(String sku, int available) {
        List<StockItem> items = stock.lockBySkus(List.of(sku));
        if (items.isEmpty()) {
            throw ApiException.notFound("No hay stock registrado para " + sku);
        }
        items.getFirst().restock(available, Instant.now(clock));
        return StockView.from(items.getFirst());
    }

    private void apply(UUID orderId, ReservationAction action) {
        List<Reservation> active = reservations.findAllByOrderIdAndStatus(orderId, ReservationStatus.RESERVED);
        if (active.isEmpty()) {
            return;
        }
        Instant now = Instant.now(clock);
        Map<String, StockItem> locked = stock.lockBySkus(active.stream().map(Reservation::getSku).toList()).stream()
                .collect(Collectors.toMap(StockItem::getSku, Function.identity()));
        active.forEach(r -> action.apply(locked.get(r.getSku()), r, now));
    }

    /** Interfaz funcional propia: permite pasar "qué hacer con cada reserva" como lambda. */
    @FunctionalInterface
    private interface ReservationAction {
        void apply(StockItem item, Reservation reservation, Instant now);
    }

    public record StockView(String sku, int available, int reserved) {
        static StockView from(StockItem s) {
            return new StockView(s.getSku(), s.getAvailable(), s.getReserved());
        }
    }
}
