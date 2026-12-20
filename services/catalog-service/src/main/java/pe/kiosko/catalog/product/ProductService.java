package pe.kiosko.catalog.product;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.kiosko.catalog.common.ApiException;
import pe.kiosko.catalog.common.PageResponse;
import pe.kiosko.catalog.product.ProductDtos.CreateProductRequest;
import pe.kiosko.catalog.product.ProductDtos.ProductResponse;
import pe.kiosko.catalog.product.ProductDtos.UpdateProductRequest;

/**
 * LÓGICA DEL CATÁLOGO, con caché.
 *
 * @Cacheable(cacheNames = "products", key = "#sku"): la PRIMERA vez que piden un SKU, Spring ejecuta
 * el método (consulta a PostgreSQL) y guarda el resultado en Redis con la llave "products::KIO-CAFE-001".
 * Las siguientes veces devuelve lo de Redis SIN ejecutar el método. "#sku" es SpEL: el parámetro sku.
 *
 * @CacheEvict: al actualizar un producto, borramos su entrada de la caché para que nadie vea el
 * precio viejo. Además, las entradas vencen solas a los 10 minutos (spring.cache.redis.time-to-live).
 *
 * OJO: la caché funciona con un PROXY. Si un método de esta clase llama a otro método @Cacheable de
 * la MISMA clase, la caché NO se aplica (la llamada interna no pasa por el proxy).
 */
@Service
public class ProductService {

    private static final String CURRENCY = "PEN";

    private final ProductRepository products;
    private final Clock clock;

    public ProductService(ProductRepository products, Clock clock) {
        this.products = products;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> list(int page, int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100), Sort.by("name"));
        return PageResponse.from(products.findAllByActiveTrue(pageable), ProductResponse::from);
    }

    @Cacheable(cacheNames = "products", key = "#sku")
    @Transactional(readOnly = true)
    public ProductResponse get(String sku) {
        return products.findBySku(sku)
                .map(ProductResponse::from)
                .orElseThrow(() -> ApiException.notFound("Producto " + sku + " no existe"));
    }

    /** Consulta por lote que usa order-service al crear un pedido (1 sola llamada HTTP para N productos). */
    @Transactional(readOnly = true)
    public List<ProductResponse> lookup(Collection<String> skus) {
        return products.findAllBySkuIn(skus).stream().map(ProductResponse::from).toList();
    }

    @Transactional
    public ProductResponse create(CreateProductRequest request) {
        if (products.existsBySku(request.sku())) {
            throw new ApiException(HttpStatus.CONFLICT, "SKU_EXISTS", "Ya existe un producto con ese SKU");
        }
        Product product = new Product(request.sku(), request.name().trim(), request.description().trim(),
                request.price(), CURRENCY, Instant.now(clock));
        return ProductResponse.from(products.save(product));
    }

    @CacheEvict(cacheNames = "products", key = "#sku")
    @Transactional
    public ProductResponse update(String sku, UpdateProductRequest request) {
        Product product = products.findBySku(sku)
                .orElseThrow(() -> ApiException.notFound("Producto " + sku + " no existe"));
        product.update(request.name().trim(), request.description().trim(), request.price(), request.active(),
                Instant.now(clock));
        return ProductResponse.from(product);
    }
}
