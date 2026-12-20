# inventory-service (puerto 8084)

**Qué hace**: stock por SKU y reservas. No recibe pedidos por HTTP: **solo reacciona a eventos**.

## Endpoints

| Método y ruta | Acceso | Qué hace |
|---|---|---|
| `GET /api/inventory/{sku}` | público | `{sku, available, reserved}` |
| `PUT /api/inventory/{sku}` | ADMIN | Reponer: `{ "available": 50 }` |

## Tablas (`inventory_db`)
`stock_items(sku PK, available, reserved)`, `reservations(order_id, sku, quantity, status)`,
`outbox_events`, `processed_events`. Seed: `V2__seed_stock.sql` (la chompa de alpaca en 0).

## Eventos

| Consume | Efecto | Produce |
|---|---|---|
| `order.created` | Reserva todo o nada | `stock.reserved` o `stock.rejected` |
| `payment.completed` | `reserved -= qty`, reservas COMMITTED | — |
| `payment.failed` | **Compensación**: `available += qty`, reservas RELEASED | — |

## Clases

| Clase | Qué hace |
|---|---|
| `stock/StockItem` | Entidad con `reserve`, `commit`, `release`, `restock` |
| `stock/Reservation`, `ReservationStatus` | Qué se reservó para cada pedido (para poder devolverlo) |
| `stock/StockItemRepository` | `lockBySkus`: `SELECT … FOR UPDATE … ORDER BY sku` |
| `stock/ReservationRepository` | Buscar reservas activas de un pedido |
| `stock/InventoryService` | Lógica de reservar / confirmar / liberar + outbox |
| `stock/InventoryListener` | 3 `@KafkaListener` |
| `stock/InventoryController` | Consultar y reponer |

## Concurrencia: el último café
Dos pedidos llegan a la vez por el único café restante:
1. Pedido A: `SELECT … FOR UPDATE` → obtiene el bloqueo de la fila `KIO-CAFE-001`.
2. Pedido B: mismo `SELECT … FOR UPDATE` → **espera**.
3. A reserva (available 1 → 0) y hace COMMIT → libera el bloqueo.
4. B continúa, lee available = 0 → `stock.rejected`.

Sin el bloqueo, ambos leerían 1 y ambos reservarían: venderías un café que no existe.
`ORDER BY sku` evita deadlocks cuando dos pedidos bloquean varios productos.
