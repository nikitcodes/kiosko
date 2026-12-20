# 6. Eventos y Kafka

## 6.1 Conceptos de Kafka en 2 minutos

| Concepto | Qué es | En Kiosko |
|---|---|---|
| **Broker** | El servidor de Kafka | 1 contenedor `kafka` (modo KRaft, sin ZooKeeper) |
| **Tópico** | Un canal con nombre, como una carpeta de mensajes | `order.created`, `stock.reserved`... |
| **Partición** | Cada tópico se divide en N "carriles" ordenados | 3 por tópico |
| **Key** | Llave del mensaje; misma key → misma partición → **orden garantizado** | el `orderId` |
| **Offset** | Posición de un mensaje dentro de la partición (0, 1, 2…) | lo ves en Kafka UI |
| **Consumer group** | Equipo de consumidores que se reparten las particiones | uno por servicio: `inventory-service`, `payment-service`... |
| **Retención** | Kafka **no borra** el mensaje al leerlo; lo guarda X días | por defecto 7 días |

Diferencia clave con una cola clásica: **cada grupo** recibe **todos** los mensajes. Por eso
`stock.reserved` lo procesan a la vez `order-service` y `payment-service`, cada uno con su copia.

## 6.2 Catálogo de tópicos

| Tópico | Productor | Consumidores (grupo) | Record Java |
|---|---|---|---|
| `order.created` | order-service | inventory-service | `OrderCreated` |
| `stock.reserved` | inventory-service | payment-service, order-service | `StockReserved` |
| `stock.rejected` | inventory-service | order-service | `StockRejected` |
| `payment.completed` | payment-service | order-service, inventory-service | `PaymentCompleted` |
| `payment.failed` | payment-service | order-service, inventory-service | `PaymentFailed` |
| `order.confirmed` | order-service | notification-service | `OrderConfirmed` |
| `order.cancelled` | order-service | notification-service | `OrderCancelled` |
| `*.DLT` | Spring Kafka (errores) | tú, a mano | el mismo JSON |

Todos se crean en `infra/kafka/create-topics.sh`. La auto-creación está **desactivada** en el broker
para que un error de tipeo falle a la vista. Los nombres viven en `libs/kiosko-events/.../Topics.java`.

## 6.3 Forma de un evento

Todos llevan `eventId` (para la idempotencia) y `occurredAt`. Ejemplo `stock.reserved`:

```json
{
  "eventId": "3f2a…",
  "occurredAt": "2026-12-19T18:00:01.120Z",
  "orderId": "9b1e…",
  "userId": "a7c4…",
  "total": 103.30,
  "currency": "PEN"
}
```

**Regla de diseño**: el evento trae lo que el siguiente paso necesita (aquí el total para cobrar),
para que el consumidor no tenga que llamar a nadie por HTTP.

Los records están en una librería compartida (`libs/kiosko-events`). Es el único código compartido,
y solo son "contratos" de datos: nada de lógica ni entidades. Alternativa en empresas: esquemas
Avro/Protobuf en un **Schema Registry**.

## 6.4 Publicar sin perder nada: Transactional Outbox

El problema ("dual write"):

```java
orders.save(order);                       // 1. guardado en PostgreSQL
kafka.send("order.created", event);       // 2. ¿y si el servicio muere justo aquí?
```

Si muere entre 1 y 2: pedido guardado, evento perdido, la saga nunca arranca. Si invertimos el orden,
el riesgo es el contrario (evento de un pedido que no existe).

La solución, en 3 piezas (`*/messaging/`):

```mermaid
flowchart LR
    subgraph TX["Una sola transacción de PostgreSQL"]
        A[INSERT orders] --> B[INSERT outbox_events]
    end
    B --> C[OutboxRelay<br/>@Scheduled cada 500 ms]
    C -->|SELECT … FOR UPDATE SKIP LOCKED| B
    C -->|send + esperar ACK| K{{Kafka}}
    C -->|UPDATE published_at| B
```

| Pieza | Qué hace |
|---|---|
| `OutboxEvent` | Entidad de la tabla `outbox_events` |
| `OutboxWriter.append` | Serializa el record a JSON y lo inserta; `Propagation.MANDATORY` exige estar dentro de la transacción de negocio |
| `OutboxRelay.publishPending` | Toma hasta 50 pendientes, publica, espera el ACK, marca `published_at` |

Garantía: **al menos una vez** (at-least-once). Nunca se pierde un evento, pero puede llegar
duplicado (si el relay publica y muere antes de marcar la fila).

> Alternativa profesional: **CDC con Debezium**, que lee el log de PostgreSQL y publica la outbox
> sin polling.

## 6.5 Consumir sin duplicar: idempotencia

Como puede haber duplicados, cada consumidor hace esto (`ProcessedEventGuard`):

```java
@KafkaListener(topics = Topics.STOCK_RESERVED)
@Transactional
public void onStockReserved(String payload) {
    StockReserved event = json.read(payload, StockReserved.class);
    if (guard.firstTime(event.eventId(), Topics.STOCK_RESERVED)) {   // INSERT en processed_events
        payments.charge(event);                                      // lógica de negocio
    }
}
```

`processed_events.event_id` es **PRIMARY KEY**: la base impide registrar el mismo evento dos veces.
Como el INSERT y la lógica van en la **misma transacción**, o quedan ambos o ninguno.

Además hay "cinturón y tirantes": `payments.order_id UNIQUE`, `reservations.existsByOrderId`, y las
transiciones de `Order` que ignoran estados finales.

## 6.6 Cuándo se confirma un mensaje (offset)

Spring Kafka confirma el offset **después** de que el método del listener termina sin excepción.
Con `@Transactional`, eso es después del COMMIT de la base:

```text
llega mensaje → BEGIN → lógica → COMMIT → confirmar offset en Kafka
```

- Excepción antes del COMMIT → rollback + Kafka reentrega → se reprocesa desde cero.
- Caída entre COMMIT y offset → Kafka reentrega → `processed_events` lo detecta → se ignora.

## 6.7 Errores, reintentos y Dead Letter Topic

`KafkaErrorConfig` registra un `DefaultErrorHandler`:

1. El listener lanza una excepción → se reintenta el **mismo** mensaje 3 veces, cada 2 s.
2. Si sigue fallando → `DeadLetterPublishingRecoverer` lo copia a `<tópico>.DLT` y el consumidor
   **sigue con el siguiente**. Sin esto, un mensaje roto bloquearía la partición para siempre.
3. `InvalidEventException` (JSON ilegible) **no se reintenta**: va directo al DLT.

## 6.8 Orden de los mensajes

- **Dentro de un tópico y una key**: orden garantizado (misma partición).
- **Entre tópicos distintos**: **no hay orden**. `payment.completed` podría procesarse en
  order-service antes que `stock.reserved`. Por eso `Order.confirm()` acepta tanto `PENDING` como
  `STOCK_RESERVED`, y `markStockReserved()` no hace nada si el pedido ya es final.

## 6.9 Configuración de Kafka en los servicios (`application.yml`)

```yaml
spring.kafka:
  bootstrap-servers: localhost:9092     # Docker: kafka:19092
  producer.acks: all                    # el broker confirma cuando el mensaje está seguro
  consumer.group-id: order-service      # el grupo de este servicio
  consumer.auto-offset-reset: earliest  # grupo nuevo → leer desde el principio
  listener.observation-enabled: true    # trazas en Jaeger a través de Kafka
```

Serializamos **texto** (StringSerializer) y convertimos JSON ↔ record nosotros con Jackson
(`OutboxWriter`, `EventJson`). Así el mensaje en Kafka UI es JSON legible.

## 6.10 Mirarlo en vivo

Kafka UI (http://localhost:8090):
- **Topics → order.created → Messages**: el JSON, la key (orderId), la partición y el offset.
- **Consumers → inventory-service**: el *lag* (mensajes pendientes) por partición. Apaga
  inventory-service, crea pedidos y mira cómo sube el lag; vuelve a encenderlo y baja a 0.
