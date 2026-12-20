package pe.kiosko.order.order;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * PEDIDO → tabla orders. Es el "agregado" principal de order-service.
 *
 * - @OneToMany(mappedBy = "order", cascade = ALL, orphanRemoval = true): un pedido tiene muchas
 *   líneas. cascade = ALL → al guardar el pedido se guardan sus líneas. mappedBy indica que la FK
 *   está del lado de OrderItem (campo "order").
 * - @Version: BLOQUEO OPTIMISTA. Hibernate agrega "WHERE version = ?" a cada UPDATE. Si dos
 *   transacciones modifican el mismo pedido a la vez, la segunda falla (OptimisticLockException)
 *   en vez de pisar en silencio los cambios de la primera. Kafka reintentará esa segunda.
 *
 * Las transiciones de estado (markStockReserved, confirm, cancel) validan desde qué estado se puede
 * pasar. Devuelven true si el estado cambió: así el que llama sabe si debe publicar un evento.
 *
 * @Entity(name = "PurchaseOrder"): nombre de la entidad en las consultas JPQL. Lo cambiamos porque
 * ORDER es palabra reservada de SQL/JPQL (ORDER BY) y "select o from Order o" puede confundir al parser.
 */
@Entity(name = "PurchaseOrder")
@Table(name = "orders")
public class Order {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "user_email", nullable = false, length = 254)
    private String userEmail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal total;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "failure_reason")
    private String failureReason;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    protected Order() {
    }

    public Order(UUID userId, String userEmail, String currency, Instant now) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.userEmail = userEmail;
        this.currency = currency;
        this.status = OrderStatus.PENDING;
        this.total = BigDecimal.ZERO;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void addItem(String sku, String productName, BigDecimal unitPrice, int quantity) {
        OrderItem item = new OrderItem(this, sku, productName, unitPrice, quantity);
        items.add(item);
        total = total.add(item.subtotal());
    }

    /** PENDING → STOCK_RESERVED */
    public boolean markStockReserved(Instant now) {
        if (status != OrderStatus.PENDING) {
            return false;
        }
        status = OrderStatus.STOCK_RESERVED;
        updatedAt = now;
        return true;
    }

    /**
     * PENDING o STOCK_RESERVED → CONFIRMED.
     * ¿Por qué también desde PENDING? Porque los eventos de tópicos distintos NO llegan en orden
     * garantizado: payment.completed podría procesarse antes que stock.reserved.
     */
    public boolean confirm(Instant now) {
        if (status.isFinal()) {
            return false;
        }
        status = OrderStatus.CONFIRMED;
        updatedAt = now;
        return true;
    }

    public boolean cancel(String reason, Instant now) {
        if (status.isFinal()) {
            return false;
        }
        status = OrderStatus.CANCELLED;
        failureReason = reason;
        updatedAt = now;
        return true;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getUserEmail() {
        return userEmail;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public String getCurrency() {
        return currency;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public List<OrderItem> getItems() {
        return List.copyOf(items);
    }
}
