# 3. Recorrido de una compra (traza completa)

Vamos a seguir **una sola petición** desde que sale de tu IntelliJ hasta que llega el correo de
confirmación: qué clase la atiende, qué SQL se ejecuta, qué evento se publica y quién lo escucha.

Escenario: Ana (correo ya verificado) compra **2 cafés** (`KIO-CAFE-001`, 32.90) y **3 chocolates**
(`KIO-CHOC-002`, 12.50). Total = 2 × 32.90 + 3 × 12.50 = **103.30 PEN**.

```mermaid
sequenceDiagram
    autonumber
    actor A as Ana
    participant GW as api-gateway
    participant O as order-service
    participant C as catalog-service
    participant K as Kafka
    participant I as inventory-service
    participant P as payment-service
    participant N as notification-service

    A->>GW: POST /api/orders (Bearer JWT)
    GW->>GW: valida JWT (firma, exp, iss, aud)
    GW->>O: reenvía la petición
    O->>O: revalida JWT + email_verified
    O->>C: GET /api/products/lookup?skus=...
    C-->>O: precios oficiales
    O->>O: TX: INSERT orders, order_items, outbox
    O-->>A: 202 Accepted {status: PENDING}
    Note over O: OutboxRelay (cada 500 ms)
    O->>K: order.created
    K->>I: order.created
    I->>I: TX: FOR UPDATE stock, reservar, outbox
    I->>K: stock.reserved
    par
        K->>O: stock.reserved → STOCK_RESERVED
    and
        K->>P: stock.reserved
        P->>P: TX: cobrar, INSERT payments, outbox
    end
    P->>K: payment.completed
    par
        K->>O: payment.completed → CONFIRMED + outbox
    and
        K->>I: payment.completed → reserva definitiva
    end
    O->>K: order.confirmed
    K->>N: order.confirmed
    N->>N: envía correo + INSERT notifications
    A->>GW: GET /api/orders/{id}
    GW->>O: reenvía
    O-->>A: 200 {status: CONFIRMED}
```

> Versión interactiva (clic en cada paso): [diagramas/saga-compra.html](diagramas/saga-compra.html)

---

## Paso 1 — El cliente envía la petición

`http/06-compras-saga.http`, petición A1:

```http
POST http://localhost:8080/api/orders
Authorization: Bearer eyJhbGciOiJSUzI1NiIsImtpZCI6Ii4uLiJ9.eyJzdWIiOi...
Content-Type: application/json

{ "items": [ { "sku": "KIO-CAFE-001", "quantity": 2 }, { "sku": "KIO-CHOC-002", "quantity": 3 } ] }
```

Fíjate en lo que **no** se envía: el precio. Si el cliente pudiera mandar el precio, mandaría 0.01.

## Paso 2 — api-gateway: seguridad en la puerta

Archivos: `api-gateway/.../config/SecurityConfig.java` y `api-gateway/.../application.yml`.

1. El filtro de Spring Security (`BearerTokenAuthenticationFilter`, versión reactiva) toma el header
   `Authorization`, quita `Bearer ` y obtiene el JWT.
2. Lee el **header** del JWT: `{"alg":"RS256","kid":"f3Kx..."}`. Busca la llave con ese `kid` en su
   caché del JWKS. La primera vez la descarga de `http://auth-service:8081/.well-known/jwks.json`
   (`spring.security.oauth2.resourceserver.jwt.jwk-set-uri`).
3. Verifica la **firma** RS256 con la llave pública. Si alguien cambió un solo carácter del payload
   (por ejemplo `"roles":["ADMIN"]`), la firma ya no coincide → **401**.
4. Valida los **claims**: `exp` no vencido, `iss = https://auth.kiosko.pe`, `aud` contiene `kiosko-api`.
5. Convierte `"roles":["CUSTOMER"]` en la autoridad `ROLE_CUSTOMER`
   (`authorities-claim-name: roles`, `authority-prefix: ROLE_`).
6. Regla de autorización: `/api/orders/**` cae en `anyExchange().authenticated()` → pasa.
7. **Enrutamiento**: la ruta `id: orders` tiene `Path=/api/orders/**` → reenvía a
   `http://order-service:8083/api/orders` con los mismos headers (incluido `Authorization`), más
   `X-Forwarded-For` con tu IP.

Nada de esto consulta a auth-service ni a ninguna base de datos (salvo descargar el JWKS una vez).
Por eso validar un JWT es tan rápido.

## Paso 3 — order-service: entra la petición

Cadena: `SecurityFilterChain` (vuelve a validar el JWT: **defensa en profundidad**) →
`DispatcherServlet` de Spring MVC → `OrderController.create(...)`.

```java
@PostMapping
public ResponseEntity<OrderResponse> create(@AuthenticationPrincipal Jwt jwt,
                                            @Valid @RequestBody CreateOrderRequest request) {
```

- `@RequestBody`: Jackson convierte el JSON en el record `CreateOrderRequest`.
- `@Valid`: se ejecutan `@NotEmpty`, `@Size(max = 20)`, `@Pattern` del SKU, `@Min(1) @Max(20)` de la
  cantidad. Si algo falla → **400** con la lista de campos (lo arma `ApiExceptionHandler`).
- `@AuthenticationPrincipal Jwt jwt`: el token ya validado, para leer sus claims.

## Paso 4 — OrderPlacementService: reglas y precios (sin transacción)

Archivo: `order-service/.../order/OrderPlacementService.java`.

1. `jwt.getClaimAsBoolean("email_verified")` debe ser `true`; si no → **403 EMAIL_NOT_VERIFIED**.
2. `userId = jwt.getSubject()` (el claim `sub`), `email = jwt.getClaimAsString("email")`.
3. Junta SKUs repetidos con `Map.merge` (`[{A,1},{A,2}]` → `{A:3}`).
4. **Llamada HTTP síncrona** a catalog (`CatalogClient.findBySkus`):

   ```text
   GET http://catalog-service:8082/api/products/lookup?skus=KIO-CAFE-001&skus=KIO-CHOC-002
   ```

   Va envuelta en el circuit breaker `catalog` (`ResilienceConfig.java`): máximo 2 s; si fallan ≥ 50%
   de las últimas llamadas, el circuito se abre 10 s y respondemos **503** sin siquiera intentar.

   En catalog-service: `ProductController.lookup` → `ProductService.lookup` →
   ```sql
   select p.* from products p where p.sku in ('KIO-CAFE-001','KIO-CHOC-002');
   ```
5. Valida que cada SKU exista y esté activo (**400** `UNKNOWN_PRODUCT` / `PRODUCT_INACTIVE`).

> ¿Por qué esta clase NO es `@Transactional`? Para no tener una conexión a la base abierta mientras
> esperamos a catalog (hasta 2 s). La transacción empieza recién en el paso 5.

## Paso 5 — OrderService.create: la transacción local + outbox

Archivo: `order-service/.../order/OrderService.java` → método `create`, anotado `@Transactional`.

Lo que Hibernate envía a `order_db` (simplificado):

```sql
BEGIN;
INSERT INTO orders (id, user_id, user_email, status, total, currency, version, created_at, updated_at)
       VALUES ('9b1e…', 'a7c4…', 'ana@kiosko.test', 'PENDING', 103.30, 'PEN', 0, now(), now());
INSERT INTO order_items (id, order_id, sku, product_name, unit_price, quantity)
       VALUES ('…', '9b1e…', 'KIO-CAFE-001', 'Café de Chanchamayo 500 g', 32.90, 2);
INSERT INTO order_items (…) VALUES ('…', '9b1e…', 'KIO-CHOC-002', 'Chocolate 70% cacao', 12.50, 3);
INSERT INTO outbox_events (event_id, topic, aggregate_id, payload, created_at)
       VALUES ('e01…', 'order.created', '9b1e…', '{"eventId":"e01…","orderId":"9b1e…",…}', now());
COMMIT;
```

**Este es el truco del patrón Outbox**: el evento se guarda en la **misma transacción** que el
pedido. Imposible que exista el pedido sin su evento o el evento sin el pedido.
`OutboxWriter.append` tiene `Propagation.MANDATORY`: si alguien lo llamara sin transacción, falla.

El JSON del evento (`libs/kiosko-events/.../OrderCreated.java`):

```json
{
  "eventId": "e01…", "occurredAt": "2026-12-19T18:00:00Z",
  "orderId": "9b1e…", "userId": "a7c4…", "userEmail": "ana@kiosko.test",
  "items": [ { "sku": "KIO-CAFE-001", "quantity": 2, "unitPrice": 32.90 },
             { "sku": "KIO-CHOC-002", "quantity": 3, "unitPrice": 12.50 } ],
  "total": 103.30, "currency": "PEN"
}
```

## Paso 6 — Respuesta al cliente: 202 Accepted

`OrderController` responde **202** con `Location: /api/orders/9b1e…` y el pedido en `PENDING`.
Ana ya tiene respuesta; el resto ocurre en segundo plano.

## Paso 7 — OutboxRelay publica en Kafka

Archivo: `order-service/.../messaging/OutboxRelay.java`, `@Scheduled(fixedDelay = 500)`.

```sql
BEGIN;
SELECT * FROM outbox_events WHERE published_at IS NULL ORDER BY id LIMIT 50 FOR UPDATE SKIP LOCKED;
-- por cada fila: kafka.send("order.created", key="9b1e…", value=payload).get(10 s)
UPDATE outbox_events SET published_at = now() WHERE id = 17;
COMMIT;
```

- **Key = orderId** → Kafka calcula `hash(key) % 3` y elige la partición. Todos los eventos del mismo
  pedido caen en la misma partición → se leen **en orden**.
- `FOR UPDATE SKIP LOCKED` permite correr 2 instancias de order-service sin publicar dos veces.
- Si Kafka confirma pero el servicio muere antes del `UPDATE`, la fila se reenvía: puede haber
  **duplicados**. Lo resolvemos en el consumidor (paso 8).

## Paso 8 — inventory-service reserva el stock

Archivo: `inventory-service/.../stock/InventoryListener.java` → `onOrderCreated`.
Grupo de consumidores: `inventory-service`.

```java
@KafkaListener(topics = Topics.ORDER_CREATED)
@Transactional
public void onOrderCreated(String payload) {
    OrderCreated event = json.read(payload, OrderCreated.class);
    if (guard.firstTime(event.eventId(), Topics.ORDER_CREATED)) {
        inventory.reserve(event);
    }
}
```

SQL en `inventory_db`:

```sql
BEGIN;
SELECT 1 FROM processed_events WHERE event_id = 'e01…';           -- ¿ya lo procesé?
INSERT INTO processed_events (event_id, topic, processed_at) VALUES ('e01…', 'order.created', now());
SELECT * FROM stock_items WHERE sku IN ('KIO-CAFE-001','KIO-CHOC-002') ORDER BY sku FOR UPDATE;
-- Java comprueba available >= cantidad para AMBOS (todo o nada)
UPDATE stock_items SET available = 98,  reserved = 2 WHERE sku = 'KIO-CAFE-001';
UPDATE stock_items SET available = 197, reserved = 3 WHERE sku = 'KIO-CHOC-002';
INSERT INTO reservations (…, order_id, sku, quantity, status) VALUES (…, '9b1e…', 'KIO-CAFE-001', 2, 'RESERVED');
INSERT INTO reservations (…) VALUES (…, '9b1e…', 'KIO-CHOC-002', 3, 'RESERVED');
INSERT INTO outbox_events (…, topic, …) VALUES (…, 'stock.reserved', …);
COMMIT;
-- recién ahora Spring Kafka confirma el offset del mensaje
```

- `FOR UPDATE` bloquea esas filas: si otro pedido quiere el último café al mismo tiempo, espera.
- `ORDER BY sku` evita **deadlocks** (todos bloquean en el mismo orden).
- El `processed_events` en la misma transacción hace al consumidor **idempotente**.

## Paso 9 — stock.reserved: dos servicios escuchan a la vez

Dos **grupos de consumidores distintos** reciben cada uno su copia del mismo mensaje:

| Grupo | Clase | Qué hace |
|---|---|---|
| `order-service` | `OrderSagaListener.onStockReserved` | `UPDATE orders SET status='STOCK_RESERVED', version=1 WHERE id=? AND version=0` |
| `payment-service` | `PaymentListener.onStockReserved` | cobra |

El `AND version = 0` es el **bloqueo optimista** (`@Version`): si otra transacción cambió el pedido
en medio, este UPDATE no afecta filas, Hibernate lanza excepción y Kafka reintenta el mensaje.

## Paso 10 — payment-service cobra

`PaymentService.charge` → `FakePaymentGateway.charge(103.30)`: 103.30 < 5000 y (80% de las veces)
sale aprobado.

```sql
BEGIN;
INSERT INTO processed_events …;
INSERT INTO payments (id, order_id, user_id, amount, currency, status) VALUES (…, '9b1e…', …, 103.30, 'PEN', 'COMPLETED');
INSERT INTO outbox_events (…, 'payment.completed', …);
COMMIT;
```

`payments.order_id` es `UNIQUE`: aunque todo lo demás fallara, la base **impide cobrar dos veces**.

## Paso 11 — payment.completed: confirmar y descontar definitivo

| Grupo | Efecto |
|---|---|
| `order-service` | comprueba que `amount` = `orders.total`; luego `Order.confirm()` → `CONFIRMED` + outbox `order.confirmed` |
| `inventory-service` | `StockItem.commit()` → `reserved -= qty`; reservas → `COMMITTED` |

## Paso 12 — notification-service manda el correo

`NotificationListener.onOrderConfirmed` → `NotificationService.orderConfirmed` → SMTP a Mailpit
(`spring.mail.host`) + `INSERT INTO notifications`. Míralo en http://localhost:8025.

## Paso 13 — Ana consulta el estado

`GET /api/orders/9b1e…` → `OrderService.get`: carga pedido + líneas en **una** consulta
(`@EntityGraph(attributePaths = "items")`) y comprueba que el pedido sea suyo (si no, **404**).

---

## Cómo cambian las tablas en el tiempo

| Después del paso | `orders.status` | `stock_items` CAFE (avail/res) | `reservations` | `payments` |
|---|---|---|---|---|
| 5 (pedido creado) | PENDING | 100 / 0 | — | — |
| 8 (reserva) | PENDING | 98 / 2 | 2 × RESERVED | — |
| 9 (order escucha) | STOCK_RESERVED | 98 / 2 | 2 × RESERVED | — |
| 10 (cobro) | STOCK_RESERVED | 98 / 2 | 2 × RESERVED | COMPLETED |
| 11 (confirmación) | **CONFIRMED** | **98 / 0** | 2 × COMMITTED | COMPLETED |

---

## Los caminos de fallo

### B. No hay stock (`KIO-ALPA-005` tiene 0 unidades)

```mermaid
sequenceDiagram
    participant O as order-service
    participant K as Kafka
    participant I as inventory-service
    participant N as notification-service
    O->>K: order.created
    K->>I: order.created
    I->>I: available 0 < 1 → no reserva NADA
    I->>K: stock.rejected
    K->>O: stock.rejected → CANCELLED ("Stock insuficiente para KIO-ALPA-005")
    O->>K: order.cancelled
    K->>N: correo "Tu pedido fue cancelado"
```

payment-service **nunca se entera**: no escucha `stock.rejected`.

### C. El pago falla → COMPENSACIÓN (2 laptops = 7198 > 5000)

```mermaid
sequenceDiagram
    participant O as order-service
    participant K as Kafka
    participant I as inventory-service
    participant P as payment-service
    O->>K: order.created
    K->>I: order.created
    I->>I: reserva 2 laptops (available 10 → 8)
    I->>K: stock.reserved
    K->>P: stock.reserved
    P->>P: 7198 > 5000 → RECHAZADO
    P->>K: payment.failed
    par
        K->>O: payment.failed → CANCELLED
    and
        K->>I: payment.failed → LIBERA la reserva (available 8 → 10)
    end
```

La línea "LIBERA la reserva" es la **compensación**: deshace el paso 2 de la saga. Compruébalo con
C0 y C3 en `06-compras-saga.http`: el stock antes y después es el mismo.

### D. catalog-service está caído

`CatalogClient` falla → circuit breaker → fallback lanza `ApiException(503, CATALOG_UNAVAILABLE)`.
**No se guarda nada** (la transacción ni empezó). Tras 5 fallos en la ventana, el circuito se abre:
durante 10 s las peticiones fallan al instante sin esperar los 2 s del timeout.

### E. Kafka está caído

El pedido **sí** se crea (la transacción solo toca `order_db`) y el cliente recibe 202. La fila de
`outbox_events` queda pendiente; `OutboxRelay` registra un warning cada medio segundo. Cuando Kafka
vuelve, publica lo acumulado y la saga continúa sola. Ningún evento se pierde.

### F. inventory-service se cae a la mitad

- **Antes del COMMIT**: la transacción se deshace; Kafka no recibió la confirmación del offset → le
  reentrega el mensaje cuando vuelva. Se procesa desde cero.
- **Después del COMMIT y antes de confirmar el offset**: Kafka reentrega el mensaje, pero
  `processed_events` ya tiene ese `eventId` → `guard.firstTime(...)` devuelve `false` → se ignora.

### G. Un mensaje corrupto ("poison pill")

`EventJson.read` lanza `InvalidEventException` → `KafkaErrorConfig` lo marca como no reintentable →
va directo a `order.created.DLT`. La partición sigue avanzando. Revísalo en Kafka UI.
