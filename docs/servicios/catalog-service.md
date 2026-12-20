# catalog-service (puerto 8082)

**Qué hace**: productos y **precios oficiales**. Es la fuente de verdad del precio: order-service se
lo pregunta en vez de confiar en el cliente.

## Endpoints

| Método y ruta | Acceso | Qué hace |
|---|---|---|
| `GET /api/products?page&size` | público | Lista paginada de productos activos |
| `GET /api/products/{sku}` | público | Un producto (**cacheado en Redis**) |
| `GET /api/products/lookup?skus=A&skus=B` | público | Varios a la vez (lo usa order-service) |
| `POST /api/products` | ADMIN | Crear |
| `PUT /api/products/{sku}` | ADMIN | Actualizar (borra la caché de ese SKU) |

## Tabla
`products(id, sku UNIQUE, name, description, price NUMERIC(12,2), currency, active, ...)`.
`V2__seed_products.sql` carga 8 productos de ejemplo.

## Eventos
Ninguno: no participa en la saga. No todo tiene que ser asíncrono.

## Clases

| Clase | Qué hace |
|---|---|
| `CatalogServiceApplication` | Arranque; `@EnableCaching` activa la caché |
| `config/SecurityConfig` | GET público; POST/PUT solo ADMIN |
| `product/Product` | Entidad (tabla `products`); `BigDecimal` para el precio |
| `product/ProductRepository` | `findBySku`, `findAllBySkuIn`, `findAllByActiveTrue(Pageable)` |
| `product/ProductService` | Lógica + `@Cacheable` / `@CacheEvict` |
| `product/ProductController` | Endpoints REST |
| `product/ProductDtos` | `ProductResponse` (Serializable, para Redis), requests de creación/edición |

## La caché paso a paso
1. `GET /api/products/KIO-CAFE-001` → el proxy de Spring mira en Redis la llave
   `catalog::products::KIO-CAFE-001`.
2. No está ("cache miss") → ejecuta `ProductService.get` → `SELECT … WHERE sku = ?` → guarda el
   resultado en Redis por 10 minutos.
3. Siguiente petición ("cache hit") → responde desde Redis **sin tocar PostgreSQL**.
4. `PUT /api/products/KIO-CAFE-001` → `@CacheEvict` borra la llave: el próximo GET vuelve a la base.

Compruébalo: `docker compose exec redis redis-cli keys '*'`.
