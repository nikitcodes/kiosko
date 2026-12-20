# 1. Arquitectura

## 1.1 La idea en una frase

Cada **capacidad del negocio** (identidad, catálogo, pedidos, inventario, pagos, notificaciones) es
un programa separado, con **su propia base de datos**, que se despliega y escala solo. Se hablan por
**HTTP** cuando necesitan una respuesta inmediata y por **eventos en Kafka** cuando basta con avisar
que algo pasó.

```mermaid
flowchart LR
    C([Cliente<br/>.http / Postman]) --> GW[API Gateway<br/>:8080]
    GW -->|/api/auth/**| AUTH[auth-service<br/>:8081]
    GW -->|/api/products/**| CAT[catalog-service<br/>:8082]
    GW -->|/api/orders/**| ORD[order-service<br/>:8083]
    GW -->|/api/inventory/**| INV[inventory-service<br/>:8084]
    GW -->|/api/payments/**| PAY[payment-service<br/>:8085]
    GW -->|/api/notifications/**| NOT[notification-service<br/>:8086]

    ORD -. "HTTP: precios" .-> CAT
    GW -. "JWKS: llave pública" .-> AUTH

    AUTH --- ADB[(auth_db)]
    CAT --- CDB[(catalog_db)]
    CAT --- R[(Redis)]
    GW --- R
    ORD --- ODB[(order_db)]
    INV --- IDB[(inventory_db)]
    PAY --- PDB[(payment_db)]
    NOT --- NDB[(notification_db)]

    ORD <==> K{{Kafka}}
    INV <==> K
    PAY <==> K
    NOT <==> K
```

> Versión interactiva: [diagramas/arquitectura.html](diagramas/arquitectura.html)

## 1.2 Las piezas y su responsabilidad

| Servicio | Responsabilidad única | Guarda | Habla con |
|---|---|---|---|
| **api-gateway** | Puerta de entrada: valida JWT, limita peticiones, enruta | nada (contadores en Redis) | todos (HTTP) |
| **auth-service** | Identidad: registro, login, tokens, 2FA, contraseñas | usuarios, sesiones, tokens | Mailpit (SMTP) |
| **catalog-service** | Productos y **precios oficiales** | productos | Redis (caché) |
| **order-service** | Pedidos y su estado; **inicia la saga** | pedidos, outbox | catalog (HTTP), Kafka |
| **inventory-service** | Stock y reservas | stock, reservas, outbox | Kafka |
| **payment-service** | Cobrar (pasarela simulada) | pagos, outbox | Kafka |
| **notification-service** | Correos de pedidos | historial de correos | Kafka, Mailpit |

**Regla de oro — "Database per Service"**: ningún servicio lee ni escribe la base de otro. Si
order-service necesita un precio, se lo **pregunta** a catalog-service. Si necesita que se descuente
stock, **publica un evento**. Esto permite cambiar el esquema de una base sin romper a nadie, y que
un servicio caído no tumbe a los demás.

Consecuencias que verás en el código:
- `orders.user_id` **no tiene llave foránea** a `users`: el usuario vive en otra base (`auth_db`).
- `order_items` guarda **una copia** del nombre y precio del producto (si el catálogo cambia mañana,
  tu pedido histórico no cambia).
- Los servicios se identifican productos por **SKU** (`KIO-CAFE-001`), un código de negocio estable.

## 1.3 Dos formas de comunicarse

### Síncrona (HTTP): "pregunto y espero"
Se usa cuando **necesito la respuesta para continuar**.

- Cliente → Gateway → servicio (todas las peticiones del usuario).
- `order-service` → `catalog-service` para obtener precios al crear un pedido
  (`order-service/.../catalog/CatalogClient.java`).

Riesgo: si catalog está caído o lento, order también se cuelga. Defensa: **circuit breaker**
(`ResilienceConfig.java`) — tras varios fallos deja de llamar durante 10 s y responde 503 al instante.

### Asíncrona (eventos en Kafka): "aviso y sigo"
Se usa cuando el que avisa **no necesita esperar** a que los demás reaccionen.

- `order-service` publica `order.created` y responde **202 Accepted** al cliente de inmediato.
- `inventory-service` escucha, reserva stock y publica `stock.reserved`.
- `payment-service` escucha, cobra y publica `payment.completed` o `payment.failed`.
- `order-service` escucha esos resultados y confirma o cancela el pedido.
- `notification-service` escucha `order.confirmed` / `order.cancelled` y manda el correo.

Ventaja: **desacoplamiento**. order-service no sabe que notification-service existe. Si mañana
agregas un servicio de puntos de fidelidad, solo se suscribe a `order.confirmed`: no tocas nada más.

## 1.4 El problema central: transacciones que cruzan servicios → SAGA

En un monolito, "crear pedido + descontar stock + cobrar" sería **un** `@Transactional`: o se guarda
todo o nada. Aquí son **3 bases distintas**: no existe una transacción que las abarque.

Solución: una **saga** = una cadena de transacciones **locales**, conectadas por eventos, donde cada
paso tiene una **compensación** que lo deshace si un paso posterior falla.

| Paso | Servicio | Acción local | Si algo falla después… |
|---|---|---|---|
| 1 | order | crear pedido `PENDING` | se marca `CANCELLED` |
| 2 | inventory | reservar stock | **compensación**: liberar la reserva |
| 3 | payment | cobrar | (es el último paso: si falla, dispara las compensaciones) |

Usamos la variante **coreografía**: no hay un "director"; cada servicio reacciona a los eventos que
le interesan. La alternativa (**orquestación**) tendría un servicio central que le dice a cada uno
qué hacer; es más fácil de seguir con sagas largas, pero centraliza la lógica.

```mermaid
sequenceDiagram
    autonumber
    participant O as order-service
    participant K as Kafka
    participant I as inventory-service
    participant P as payment-service
    participant N as notification-service
    O->>K: order.created
    K->>I: order.created
    I->>K: stock.reserved
    K->>P: stock.reserved
    K->>O: stock.reserved (PENDING → STOCK_RESERVED)
    P->>K: payment.completed
    K->>O: payment.completed (→ CONFIRMED)
    K->>I: payment.completed (reserva → definitiva)
    O->>K: order.confirmed
    K->>N: order.confirmed (correo)
```

El detalle paso a paso, con los caminos de fallo, está en
[03-recorrido-de-una-compra.md](03-recorrido-de-una-compra.md).

## 1.5 Consistencia eventual

Justo después del `POST /api/orders`, el pedido está `PENDING` aunque al final quede `CONFIRMED`.
Durante unos cientos de milisegundos, las bases **no coinciden** entre sí (el stock ya está
reservado pero el pedido aún dice PENDING). A eso se le llama **consistencia eventual**: el sistema
*llega* a un estado coherente, pero no al instante. Es el precio de no tener una transacción global,
y la razón por la que el endpoint responde **202** y no **201**.

## 1.6 Patrones aplicados (y dónde verlos)

| Patrón | Para qué | Dónde |
|---|---|---|
| API Gateway | Un solo punto de entrada, seguridad en la puerta | `api-gateway/` |
| Database per Service | Independencia de datos | `infra/postgres/init/01-create-databases.sh` |
| Saga (coreografía) | Consistencia sin transacción global | listeners de order/inventory/payment |
| Transactional Outbox | Nunca guardar en BD sin publicar (ni al revés) | `*/messaging/Outbox*.java` |
| Consumidor idempotente | Tolerar mensajes duplicados | `*/messaging/ProcessedEventGuard.java` |
| Dead Letter Topic | Que un mensaje roto no bloquee la cola | `*/messaging/KafkaErrorConfig.java` |
| Circuit Breaker | No colgarse si otro servicio cae | `order-service/.../ResilienceConfig.java` |
| Cache-aside | Leer rápido datos que cambian poco | `catalog-service/.../ProductService.java` |
| Token Bucket (rate limit) | Frenar fuerza bruta por IP | `api-gateway/application.yml` |
| Bloqueo pesimista | Evitar vender el mismo stock dos veces | `StockItemRepository.lockBySkus` |
| Bloqueo optimista | Detectar escrituras concurrentes | `@Version` en `Order` |
| Defensa en profundidad | Cada servicio revalida el JWT | `*/config/SecurityConfig.java` |
| Trazas distribuidas | Seguir una petición por 4 servicios | OpenTelemetry → Jaeger |

## 1.7 ¿Por qué estas tecnologías?

- **Spring Boot 4.1 / Java 21**: estándar de facto del backend Java en empresas (bancos y fintech
  en Perú incluidos). Java 21 es LTS y trae records, `switch` moderno y `List.getFirst()`.
- **Spring Cloud Gateway (WebFlux)**: un proxy hace muy poco trabajo por petición y mucho esperar
  red; el modelo reactivo atiende miles de conexiones con pocos hilos.
- **PostgreSQL**: relacional, robusto, y tiene `FOR UPDATE SKIP LOCKED`, que usamos en la outbox.
- **Kafka**: log de eventos persistente; permite releer mensajes, tiene consumidores en grupo y
  garantiza orden por partición. RabbitMQ también serviría; Kafka es lo más pedido en el mercado.
- **Redis**: memoria rápida para la caché del catálogo y los contadores del rate limiter.
- **Flyway**: el esquema de cada base está versionado en Git junto al código.
- **Mailpit / Jaeger / Kafka UI**: herramientas para **ver** lo que pasa mientras aprendes.

## 1.8 Lo que este proyecto NO es (y conviene saberlo)

Para una tienda de este tamaño, en la vida real lo correcto sería un **monolito modular**: un solo
despliegue con módulos bien separados. Los microservicios pagan un costo alto (red, consistencia
eventual, operación, depuración) que solo compensa con equipos grandes o partes que escalan muy
distinto. Este proyecto los usa **para aprender**. Saber explicar *cuándo no* usarlos es una
pregunta típica de entrevista.
