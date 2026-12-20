# payment-service (puerto 8085)

**Qué hace**: cobra los pedidos con una **pasarela simulada** y publica el resultado.

## Endpoints (solo ADMIN)

| Método y ruta | Qué hace |
|---|---|
| `GET /api/payments` | Últimos 50 pagos |
| `GET /api/payments/order/{orderId}` | Pago de un pedido |

## Tabla
`payments(order_id UNIQUE, amount, status COMPLETED/FAILED, failure_reason, ...)` + outbox + processed.
El `UNIQUE` en `order_id` hace **imposible cobrar dos veces** el mismo pedido.

## Eventos

| Consume | Produce |
|---|---|
| `stock.reserved` | `payment.completed` o `payment.failed` |

## Reglas de la pasarela falsa (`FakePaymentGateway`)

| Condición | Resultado |
|---|---|
| monto > `kiosko.payment.max-amount` (5000) | rechazado siempre ("límite") |
| azar < `failure-rate` (0.2 → 20%) | rechazado ("fondos insuficientes") |
| en otro caso | aprobado |

Cambia `PAYMENT_FAILURE_RATE` en `.env` (0 = nunca falla al azar, 1 = siempre) y reinicia el servicio.

## Clases

| Clase | Qué hace |
|---|---|
| `payment/PaymentProperties` | `kiosko.payment.*` tipado |
| `payment/FakePaymentGateway` | Decide aprobar o rechazar |
| `payment/Payment`, `PaymentStatus`, `PaymentRepository` | Tabla `payments` |
| `payment/PaymentService` | Cobra, guarda, escribe el evento en la outbox |
| `payment/PaymentListener` | `@KafkaListener(stock.reserved)` |
| `payment/PaymentController` | Consulta (ADMIN) |

> En una pasarela real (Culqi, Niubiz, Stripe), los datos de la tarjeta **nunca** tocan tu backend:
> el frontend los envía directo a la pasarela y tú recibes un token. Así no cargas con PCI-DSS.
