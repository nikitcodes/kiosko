# 9. Pruebas y experimentos

## 9.1 Pruebas manuales de la API

| Archivo | Qué prueba |
|---|---|
| `http/01-registro-y-verificacion.http` | Registro, lectura del correo en Mailpit, verificación, token de un solo uso |
| `http/02-login-refresh-logout.http` | Login, `/me`, refresh, **detección de reuso**, logout |
| `http/03-verificacion-en-dos-pasos.http` | Setup, enable, login en dos pasos, código de recuperación, disable |
| `http/04-recuperar-y-cambiar-contrasena.http` | Olvidé mi contraseña, reset, cambio |
| `http/05-catalogo-e-inventario.http` | Catálogo, caché, operaciones de ADMIN, 403 |
| `http/06-compras-saga.http` | Camino feliz, sin stock, pago rechazado + compensación |
| `http/07-pruebas-de-seguridad.http` | JWT alterado, `alg:none`, 403, IDOR, bloqueo, rate limit, enumeración |

En **IntelliJ**: abre el archivo → entorno `local` → ▶ en cada petición. Las variables
(`accessToken`, `orderId`...) se guardan solas gracias a los scripts `> {% … %}`.
`http-client.private.env.json` tiene la contraseña del admin (copiada de `.env`, ignorada por Git).

En **Postman**: Import → `postman/kiosko.postman_collection.json`. En la colección → pestaña
**Variables** → pon `adminPassword` (el valor de `ADMIN_PASSWORD` en `.env`). Los scripts de cada
petición (pestaña *Scripts → Post-response*) guardan los tokens.

## 9.2 Pruebas automáticas

```bash
mvn verify
```

| Prueba | Qué comprueba |
|---|---|
| `TotpServiceTest` | Los **vectores oficiales del RFC 6238**, anti-replay, formato |
| `SecretCipherTest` | Cifrar/descifrar, IV distinto en cada cifrado, AAD por usuario |
| `PasswordPolicyTest` | Frases válidas; rechazo de cortas, comunes, repetitivas y con el correo |
| `SecureTokensTest` | Longitud, unicidad y formato URL-safe de los tokens; hash determinista |

Siguiente nivel (ejercicio): pruebas de integración con **Testcontainers** (levantan PostgreSQL y
Kafka reales en Docker durante el test) para el bloqueo de cuenta, la rotación de refresh tokens y
la saga completa.

## 9.3 Experimentos: rompe el sistema a propósito

| Experimento | Cómo | Qué deberías ver |
|---|---|---|
| **Catálogo caído** | `docker compose stop catalog-service` y crea un pedido | 503 `CATALOG_UNAVAILABLE`. Tras 5 fallos, las respuestas son instantáneas (circuito abierto). `start` y espera 10 s |
| **Kafka caído** | `docker compose stop kafka` y crea un pedido | 202 igual; el pedido queda PENDING; en `outbox_events` hay filas con `published_at` NULL; logs con warnings. `start kafka` → la saga sigue sola |
| **Inventario caído** | `docker compose stop inventory-service`, crea 3 pedidos | En Kafka UI, el grupo `inventory-service` acumula lag. Al encenderlo, procesa los 3 |
| **Duplicados** | En Kafka UI → `order.created` → *Produce message* con el mismo JSON de un mensaje existente | inventory **no** reserva dos veces (log y `processed_events`) |
| **Mensaje basura** | Produce `{esto no es json` en `stock.reserved` | Va directo a `stock.reserved.DLT`; la partición sigue |
| **Carrera por el último producto** | `PUT /api/inventory/KIO-PISCO-004 {"available":1}` y lanza 2 pedidos casi a la vez | Uno CONFIRMED, otro CANCELLED por stock. Nunca `available` negativo |
| **Pago siempre falla** | `PAYMENT_FAILURE_RATE=1` en `.env` y reinicia payment-service | Todos los pedidos CANCELLED y el stock vuelve (compensación) |
| **Escalar un consumidor** | `docker compose --profile apps up -d --scale inventory-service=2` | En Kafka UI, las 3 particiones se reparten entre 2 instancias |
| **Token manipulado** | Cambia `"CUSTOMER"` por `"ADMIN"` en el payload (jwt.io) y úsalo | 401: la firma ya no coincide |

## 9.4 Ver una compra en Jaeger
1. Crea un pedido.
2. http://localhost:16686 → Service `api-gateway` → **Find Traces**.
3. Abre la traza de `POST /api/orders`: verás el gateway, order-service y la llamada HTTP a
   catalog-service, con lo que tardó cada uno.

Límite conocido: la traza del HTTP no continúa a través de la outbox, porque el evento lo publica
`OutboxRelay` más tarde, en otro hilo. Para unirlas habría que guardar el `traceparent` en la fila
de la outbox y ponerlo como header del mensaje Kafka (buen ejercicio).
