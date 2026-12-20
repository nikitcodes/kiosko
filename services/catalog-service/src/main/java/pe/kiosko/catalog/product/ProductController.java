package pe.kiosko.catalog.product;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pe.kiosko.catalog.common.PageResponse;
import pe.kiosko.catalog.product.ProductDtos.CreateProductRequest;
import pe.kiosko.catalog.product.ProductDtos.ProductResponse;
import pe.kiosko.catalog.product.ProductDtos.UpdateProductRequest;

/**
 * GET  /api/products?page=0&size=20       lista paginada (público)
 * GET  /api/products/{sku}                un producto (público, cacheado)
 * GET  /api/products/lookup?skus=A,B      varios a la vez (lo usa order-service)
 * POST /api/products                      crear (ADMIN)
 * PUT  /api/products/{sku}                actualizar (ADMIN)
 *
 * @PathVariable toma un trozo de la URL ({sku}). @RequestParam toma un parámetro (?skus=...).
 * Spring convierte "A,B,C" en un Set<String> automáticamente.
 */
@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductService service;

    public ProductController(ProductService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<ProductResponse> list(@RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return service.list(page, size);
    }

    @GetMapping("/lookup")
    public List<ProductResponse> lookup(@RequestParam @Size(min = 1, max = 50) Set<String> skus) {
        return service.lookup(skus);
    }

    @GetMapping("/{sku}")
    public ProductResponse get(@PathVariable String sku) {
        return service.get(sku);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductResponse create(@Valid @RequestBody CreateProductRequest request) {
        return service.create(request);
    }

    @PutMapping("/{sku}")
    public ProductResponse update(@PathVariable String sku, @Valid @RequestBody UpdateProductRequest request) {
        return service.update(sku, request);
    }
}
