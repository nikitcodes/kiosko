# Threat model: kiosko
<!-- threat-model-format: 1 -->

> Borrador escrito con la skill `security-audit` (Cloudflare). Lo que está marcado **(assumed)** es
> una suposición: corrígelo si no es así. El archivo es un borrador hasta que lo revises.

## System
E-commerce de práctica con 7 microservicios Spring Boot (`services/*`) detrás de un API Gateway, con
PostgreSQL (una base por servicio), Kafka y Redis, desplegado con Docker Compose en una sola máquina
de desarrollo. auth-service emite JWT RS256 y refresh tokens opacos; los demás servicios solo
validan JWT. No hay frontend. No se publican a producción: `http/`, `postman/`, `docs/` y los tests
no forman parte del sistema en ejecución. Todos los puertos se publican solo en `127.0.0.1` **(assumed)**.

## Principals
- P1 Cliente anónimo: cualquiera que llega al gateway en :8080. Controls: ruta, headers (incluido `X-Forwarded-For`), cuerpo JSON, tokens de correo y refresh tokens que haya obtenido. Trusted for: nada.
- P2 Cliente autenticado (rol CUSTOMER): tiene un JWT válido propio. Controls: lo mismo que P1 más ids en la URL (`/api/orders/{id}`). Trusted for: sus propios pedidos, perfil, sesiones y 2FA.
- P3 Administrador (rol ADMIN): JWT con `roles: ["ADMIN"]`. Controls: catálogo, stock, listado de usuarios y pagos. Trusted for: administrar catálogo, stock y desbloquear cuentas; no para leer secretos.
- P4 Proceso con acceso a la red interna o al host: puede conectarse a Kafka (:9092), PostgreSQL, Redis, Kafka UI. Controls: mensajes en cualquier tópico. Trusted for: nada en producción; en el entorno local se acepta (ver N1) **(assumed)**.
- P5 Operador: escribe `.env` (contraseñas de BD, `TOTP_ENCRYPTION_KEY`, admin inicial). Trusted for: todo.

## Assets
- A1 Contraseñas, sesiones (refresh tokens) y access tokens de los usuarios: robar una sesión = tomar la cuenta.
- A2 Secretos TOTP y códigos de recuperación: permiten saltar el segundo factor.
- A3 Llave privada RSA de auth-service (`jwt-private.pem`): permite fabricar tokens de cualquier usuario o ADMIN.
- A4 Integridad de pedidos y pagos: un pedido CONFIRMED sin pago correcto es pérdida de dinero.
- A5 Stock: vender unidades que no existen.
- A6 Datos personales (correos, nombres) y la existencia misma de una cuenta.

## Wanted
- W1 Toma de cuenta: login, refresh, recuperación de contraseña o 2FA que aceptan una credencial vencida, usada, de otro usuario o adivinable. Where: S2, S3. Why: es el activo principal (A1, A2).
- W2 Un servicio acepta un JWT que no emitió auth-service, con otro `iss`/`aud`, alterado o vencido. Where: S1, S4. Why: A3 y defensa en profundidad.
- W3 Un CUSTOMER lee o cambia datos de otro (pedidos, notificaciones, sesiones) o usa una operación de ADMIN. Where: S3, S4.
- W4 Un pedido queda CONFIRMED sin el pago correspondiente, o se reserva el mismo stock dos veces. Where: S4, S5.
- W5 Descubrir qué correos tienen cuenta por diferencias de respuesta o de tiempo **(assumed)**. Where: S2.

## Not wanted
- N1 Falta de TLS, de autenticación SASL/ACL en Kafka y de autenticación en Kafka UI/Redis en el Docker Compose local. Reason: entorno de desarrollo en una sola máquina, puertos en 127.0.0.1. Source: `docs/04-seguridad-y-login.md` §4.16 y §4.18.
- N2 Bloquear la cuenta de otra persona con 5 contraseñas incorrectas (y que el 423 revele que existe). Reason: compromiso aceptado del bloqueo por intentos. Source: `docs/04-seguridad-y-login.md` §4.7.
- N3 Un access token sigue siendo válido hasta 15 minutos después de logout o cambio de contraseña. Reason: diseño de JWT de vida corta. Source: `docs/04-seguridad-y-login.md` §4.11.

## Validation
- V1 Un hallazgo nombra la petición HTTP (o el mensaje Kafka), el principal que la envía y el camino de código hasta la operación afectada, con archivo y método.
- V2 Para comprobarlo: `mvn verify` (pruebas unitarias) y, con el stack local (`docker compose --profile apps up -d --build`), las peticiones de `http/07-pruebas-de-seguridad.http`.

## Surfaces
### S1 Gateway
- paths: `services/api-gateway/**`
- reached by: P1, P2, P3
- input: toda petición HTTP del cliente; header `Authorization`; IP de origen.
- invariants:
  - I1 Toda ruta fuera de `/api/auth/**`, GET de `/api/products/**` y `/api/inventory/**`, y `/actuator/health/**` exige un JWT válido. Enforced: `services/api-gateway/src/main/java/pe/kiosko/gateway/config/SecurityConfig.java` `securityWebFilterChain`.
  - I2 El JWT se valida con la llave del JWKS de auth-service, `iss = https://auth.kiosko.pe` y `aud ∋ kiosko-api`. Enforced: `services/api-gateway/src/main/resources/application.yml` `spring.security.oauth2.resourceserver.jwt`.
  - I3 Login, 2FA, registro y recuperación tienen límite de peticiones por IP. Enforced: `application.yml` ruta `auth-sensitive`, `RateLimitConfig.clientIpKeyResolver`.
- sinks: reenvío a los servicios internos.

### S2 Endpoints públicos de autenticación
- paths: `services/auth-service/src/main/java/pe/kiosko/auth/auth/**`, `services/auth-service/src/main/java/pe/kiosko/auth/email/**`, `services/auth-service/src/main/java/pe/kiosko/auth/password/**`, `services/auth-service/src/main/java/pe/kiosko/auth/token/**`, `services/auth-service/src/main/java/pe/kiosko/auth/mfa/**`
- reached by: P1
- input: correo, contraseña, `mfaToken`, código TOTP o de recuperación, refresh token, tokens de correo.
- invariants:
  - I4 Un refresh token se acepta una sola vez; presentar uno ya rotado revoca toda su familia. Enforced: `token/RefreshTokenService.java` `rotate`.
  - I5 Los tokens de correo y los retos MFA son de un solo uso, vencen y se buscan por SHA-256 con `FOR UPDATE`. Enforced: `email/OneTimeTokenService.java` `consume`, `mfa/MfaService.java` `completeLogin`.
  - I6 5 fallos consecutivos (contraseña o código 2FA) bloquean la cuenta 15 min; una contraseña correcta no reinicia el contador mientras falte el 2FA. Enforced: `auth/AuthService.java` `login`, `mfa/MfaService.java` `completeLogin`, `user/User.java` `registerFailedLogin`.
  - I7 Un código TOTP ya aceptado no se acepta otra vez. Enforced: `mfa/TotpService.java` `verify` (`totp_last_used_step`).
  - I8 Registro, reenvío y "olvidé mi contraseña" responden igual exista o no el correo. Enforced: `auth/AuthService.java` `register`, `email/EmailVerificationService.java` `resend`, `password/PasswordService.java` `forgot`.
- sinks: emisión de tokens (`token/TokenIssuer.java`), cambio de `password_hash`, envío de correos.

### S3 Endpoints autenticados y de administración de auth-service
- paths: `services/auth-service/src/main/java/pe/kiosko/auth/admin/**`, `services/auth-service/src/main/java/pe/kiosko/auth/config/**`
- reached by: P2, P3
- input: JWT, contraseña actual, códigos 2FA, ids de usuario (admin).
- invariants:
  - I9 Activar el 2FA exige la contraseña actual; desactivarlo exige contraseña y un código válido. Enforced: `mfa/MfaService.java` `enable`, `disable`.
  - I10 `/api/auth/admin/**` exige `ROLE_ADMIN`. Enforced: `config/SecurityConfig.java` `securityFilterChain`.
  - I11 Cambiar o recuperar la contraseña revoca todos los refresh tokens del usuario. Enforced: `password/PasswordService.java` `applyNewPassword`.
- sinks: `users`, `refresh_tokens`, `recovery_codes`.

### S4 APIs de negocio
- paths: `services/catalog-service/**`, `services/order-service/**`, `services/inventory-service/**`, `services/payment-service/**`, `services/notification-service/**`
- reached by: P1 (solo GET públicos), P2, P3
- input: JWT, SKUs y cantidades, ids de pedido.
- invariants:
  - I12 Cada servicio revalida el JWT por su cuenta. Enforced: `*/config/SecurityConfig.java` + `application.yml` de cada servicio.
  - I13 Un pedido solo lo ve su dueño o un ADMIN; a otros se responde 404. Enforced: `order-service/.../order/OrderService.java` `get`.
  - I14 El precio lo pone catalog-service, nunca el cliente. Enforced: `order-service/.../order/OrderPlacementService.java` `place`.
  - I15 Sin `email_verified = true` en el JWT no se crea un pedido. Enforced: `OrderPlacementService.place`.
  - I16 Escribir catálogo, stock y leer pagos exige `ROLE_ADMIN`. Enforced: `SecurityConfig` de catalog, inventory y payment.
- sinks: `orders`, `stock_items`, `products`.

### S5 Consumidores de Kafka
- paths: `services/*/src/main/java/pe/kiosko/*/messaging/**`, `services/*/src/main/java/pe/kiosko/*/*/*Listener.java`
- reached by: P4 (y los servicios productores)
- input: JSON de los eventos de `libs/kiosko-events`.
- invariants:
  - I17 Cada evento se procesa una sola vez por servicio (PK en `processed_events`). Enforced: `messaging/ProcessedEventGuard.java` `firstTime`.
  - I18 Un pedido solo pasa a CONFIRMED si el monto pagado es igual a su total. Enforced: `order-service/.../order/OrderService.java` `confirm`.
  - I19 La reserva de stock es todo o nada y bloquea las filas en orden de SKU. Enforced: `inventory-service/.../stock/InventoryService.java` `reserve`, `StockItemRepository.lockBySkus`.
- sinks: cambios de estado de pedidos, stock y pagos.

## Global invariants
- G1 Ningún secreto se guarda en claro: contraseñas BCrypt, tokens SHA-256, secretos TOTP AES-256-GCM. Enforced: `auth-service/.../config/SecurityConfig.java` `passwordEncoder`, `common/SecureTokens.java`, `mfa/SecretCipher.java`.
- G2 Solo auth-service tiene la llave privada RSA; los demás reciben solo la pública por JWKS. Enforced: `auth-service/.../keys/RsaKeyManager.java`, `token/JwksController.java`.
- G3 Todo cambio de estado que otros servicios deben conocer se escribe en la outbox en la misma transacción. Enforced: `*/messaging/OutboxWriter.java` `append` (`Propagation.MANDATORY`).
