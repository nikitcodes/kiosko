# order-service (puerto 8083)

**Qué hace**: crea pedidos, **inicia la saga** y lleva el estado del pedido según los eventos de
inventario y pagos.

## Endpoints

| Método y ruta | Acceso | Qué hace |
|---|---|---|
| `POST /api/orders` | JWT + `email_verified` | Crea pedido → **202** `PENDING` |
| `GET /api/orders` | JWT | Mis pedidos (resumen) |
| `GET /api/orders/{id}` | JWT (dueño o ADMIN) | Detalle con líneas |
| `GET /api/orders/admin/all` | ADMIN | Todos |

## Tablas (`order_db`)
`orders`, `order_items`, `outbox_events`, `processed_events`.

## Eventos

| Produce | Cuándo |
|---|---|
| `order.created` | al crear el pedido |
| `order.confirmed` | al recibir `payment.completed` |
| `order.cancelled` | al recibir `stock.rejected` o `payment.failed` |

| Consume | Efecto |
|---|---|
| `stock.reserved` | PENDING → STOCK_RESERVED |
| `stock.rejected` | → CANCELLED |
| `payment.completed` | → CONFIRMED |
| `payment.failed` | → CANCELLED |

## Máquina de estados

```mermaid
stateDiagram-v2
    [*] --> PENDING: POST /api/orders
    PENDING --> STOCK_RESERVED: stock.reserved
    PENDING --> CANCELLED: stock.rejected
    STOCK_RESERVED --> CONFIRMED: payment.completed
    STOCK_RESERVED --> CANCELLED: payment.failed
    PENDING --> CONFIRMED: payment.completed (llegó antes que stock.reserved)
    CONFIRMED --> [*]
    CANCELLED --> [*]
```

La transición `PENDING → CONFIRMED` existe porque Kafka **no garantiza orden entre tópicos
distintos**: `payment.completed` podría procesarse antes que `stock.reserved`.

## Clases

| Clase | Qué hace | Se conecta con |
|---|---|---|
| `order/OrderController` | Endpoints; responde 202 + `Location` | `OrderPlacementService`, `OrderService` |
| `order/OrderPlacementService` | Valida `email_verified`, consulta precios (sin transacción) | `CatalogClient`, `OrderService` |
| `order/OrderService` | Transacciones: crear, confirmar, cancelar + outbox | `OrderRepository`, `OutboxWriter` |
| `order/Order`, `OrderItem`, `OrderStatus` | Agregado pedido, líneas, estados; `@Version` | tablas `orders`, `order_items` |
| `order/OrderRepository` | `findWithItemsById` (`@EntityGraph`), `findAllByUserId` | `order_db` |
| `order/OrderSagaListener` | 4 `@KafkaListener` de la saga | `ProcessedEventGuard`, `OrderService` |
| `catalog/CatalogClient` | HTTP a catalog con circuit breaker | catalog-service |
| `config/ResilienceConfig` | Umbrales del circuit breaker y timeout de 2 s | `CatalogClient` |
| `messaging/*` | Outbox, idempotencia, DLT (ver [06](../06-eventos-y-kafka.md)) | Kafka, `order_db` |
