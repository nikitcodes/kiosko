# api-gateway (puerto 8080)

**Qué hace**: es la única puerta de entrada. Valida el JWT, limita peticiones por IP en las rutas
de login y enruta cada petición al servicio correcto según la URL. No tiene base de datos ni lógica
de negocio.

**Tecnología**: Spring Cloud Gateway sobre **WebFlux** (reactivo). En vez de un hilo bloqueado por
petición, unos pocos hilos atienden muchas conexiones mientras esperan la red. Por eso verás `Mono`
y `ServerHttpSecurity` en vez de `HttpSecurity`.

## Rutas (`application.yml`)

| id | Path | Destino | Filtros |
|---|---|---|---|
| `auth-sensitive` | `/api/auth/login`, `/login/2fa`, `/register`, `/password/forgot`, `/password/reset`, `/verify-email/resend` | auth-service | `RequestRateLimiter` (10/min por IP) |
| `auth` | `/api/auth/**` | auth-service | — |
| `catalog` | `/api/products/**` | catalog-service | — |
| `orders` | `/api/orders/**` | order-service | — |
| `inventory` | `/api/inventory/**` | inventory-service | — |
| `payments` | `/api/payments/**` | payment-service | — |
| `notifications` | `/api/notifications/**` | notification-service | — |

Se evalúan en orden: por eso `auth-sensitive` va antes que `auth`.

## Clases

| Clase | Qué hace | Se conecta con |
|---|---|---|
| `GatewayApplication` | Arranque | — |
| `config/SecurityConfig` | Reglas: `/api/auth/**` y GET de catálogo/inventario públicos; el resto exige JWT. CORS para un frontend futuro | JWKS de auth-service (vía `jwk-set-uri`) |
| `config/RateLimitConfig` | Bean `clientIpKeyResolver`: la llave del rate limit es la IP | Redis (contadores) |

## Lo que pasa con cada petición
1. `SecurityWebFilterChain`: si hay `Authorization: Bearer`, valida el JWT; si la ruta no es pública
   y no hay token válido → 401.
2. Busca la primera ruta cuyo `Path` coincide.
3. Aplica sus filtros (rate limiter si corresponde → 429 si no hay fichas).
4. Reenvía la petición (con `Authorization` intacto y `X-Forwarded-For`) y devuelve la respuesta.

**Nota**: si mandas un token inválido a una ruta pública, igual recibes 401 (el filtro intenta
validarlo porque está presente). No envíes `Authorization` a `/login` o `/refresh`.
