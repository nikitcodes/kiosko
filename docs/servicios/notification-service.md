# notification-service (puerto 8086)

**Qué hace**: escucha `order.confirmed` y `order.cancelled` y envía un correo al cliente (Mailpit).
Es el mejor ejemplo del **desacoplamiento** por eventos: order-service no sabe que existe.

## Endpoints

| Método y ruta | Acceso | Qué hace |
|---|---|---|
| `GET /api/notifications/me` | JWT | Mis correos (filtra por el claim `email`) |

## Tablas
`notifications` (historial) y `processed_events`.

## Eventos

| Consume | Efecto |
|---|---|
| `order.confirmed` | correo "Tu pedido fue confirmado" |
| `order.cancelled` | correo "Tu pedido fue cancelado" con el motivo |

## Clases

| Clase | Qué hace |
|---|---|
| `notification/NotificationListener` | 2 `@KafkaListener` + idempotencia |
| `notification/NotificationService` | Arma el correo, lo envía (`JavaMailSender`) y lo registra |
| `notification/Notification`, `NotificationRepository` | Historial |
| `notification/NotificationController` | `/me` |

Si el SMTP falla, la excepción hace rollback (no queda en `processed_events`) y Kafka reintenta: el
correo se vuelve a intentar 3 veces; si sigue fallando va a `order.confirmed.DLT`.
