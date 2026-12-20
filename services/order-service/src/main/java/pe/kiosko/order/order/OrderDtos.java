package pe.kiosko.order.order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class OrderDtos {

    private OrderDtos() {
    }

    /**
     * Lo que manda el cliente: SOLO sku y cantidad. Nunca aceptamos el precio del cliente
     * (podría mandar precio 0.01); el precio lo pone catalog-service.
     * List<@Valid ItemRequest>: valida también cada elemento de la lista.
     */
    public record CreateOrderRequest(
            @NotEmpty @Size(max = 20) List<@Valid ItemRequest> items) {
    }

    public record ItemRequest(
            @NotBlank @Pattern(regexp = "[A-Z0-9-]{3,40}") String sku,
            @Min(1) @Max(20) int quantity) {
    }

    public record OrderResponse(UUID id, OrderStatus status, BigDecimal total, String currency, String failureReason,
                                List<ItemResponse> items, Instant createdAt, Instant updatedAt) {

        static OrderResponse from(Order order) {
            List<ItemResponse> items = order.getItems().stream()
                    .map(i -> new ItemResponse(i.getSku(), i.getProductName(), i.getUnitPrice(), i.getQuantity(), i.subtotal()))
                    .toList();
            return new OrderResponse(order.getId(), order.getStatus(), order.getTotal(), order.getCurrency(),
                    order.getFailureReason(), items, order.getCreatedAt(), order.getUpdatedAt());
        }
    }

    public record ItemResponse(String sku, String productName, BigDecimal unitPrice, int quantity, BigDecimal subtotal) {
    }

    /** Versión resumida para listados (sin líneas: evita cargar todas las líneas de todos los pedidos). */
    public record OrderSummary(UUID id, OrderStatus status, BigDecimal total, String currency, Instant createdAt) {

        static OrderSummary from(Order order) {
            return new OrderSummary(order.getId(), order.getStatus(), order.getTotal(), order.getCurrency(),
                    order.getCreatedAt());
        }
    }
}
