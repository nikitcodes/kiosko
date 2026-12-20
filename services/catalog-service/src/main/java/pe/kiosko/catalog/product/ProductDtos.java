package pe.kiosko.catalog.product;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.Serializable;
import java.math.BigDecimal;

public final class ProductDtos {

    private ProductDtos() {
    }

    /**
     * Respuesta pública de un producto. Implementa Serializable porque se guarda en la caché de
     * Redis con serialización Java (Redis guarda bytes; hay que convertir el objeto a bytes).
     */
    public record ProductResponse(String sku, String name, String description, BigDecimal price,
                                  String currency, boolean active) implements Serializable {

        static ProductResponse from(Product p) {
            return new ProductResponse(p.getSku(), p.getName(), p.getDescription(), p.getPrice(),
                    p.getCurrency(), p.isActive());
        }
    }

    public record CreateProductRequest(
            @NotBlank @Pattern(regexp = "[A-Z0-9-]{3,40}", message = "solo mayúsculas, números y guiones") String sku,
            @NotBlank @Size(max = 150) String name,
            @NotBlank @Size(max = 1000) String description,
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal price) {
    }

    public record UpdateProductRequest(
            @NotBlank @Size(max = 150) String name,
            @NotBlank @Size(max = 1000) String description,
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal price,
            boolean active) {
    }
}
