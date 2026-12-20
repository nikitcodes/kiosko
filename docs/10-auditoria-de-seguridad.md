# 10. Auditoría de seguridad

## 10.1 Qué se hizo (y qué no)

| | |
|---|---|
| Herramienta | Skill `security-audit` de Cloudflare, en **modo guía** (revisión enfocada, sin sub-agentes) |
| Alcance | auth-service completo, api-gateway, el camino de compra (order → inventory → payment) y la configuración de Docker |
| Método | Por cada credencial (contraseña, access token, refresh token, reto MFA, código TOTP, códigos de recuperación, tokens de correo) se siguió su ciclo **emitir → guardar → enviar → usar → renovar → revocar**, buscando cualquier "puerta paralela" a la misma identidad. Clases de ataque de `WEB-PROTOCOL-AND-AUTH.md`, `PROTOCOLS-RPC-AND-MESSAGING.md` y `DATA-ISOLATION-AND-LIFECYCLE.md` |
| Referencia | [`THREAT-MODEL.md`](../THREAT-MODEL.md) (borrador escrito para esta revisión) |
| No se hizo | Ejecutar el código (no se pudo compilar: Maven Central estaba bloqueado en el entorno de la revisión), revisar CVE de dependencias (requiere enviar nombres de paquetes a OSV), ni la auditoría completa por unidades (ver 10.6) |

Severidad según la escala de la skill: **critical** (sin autenticación → ejecución de código o toma de
cualquier cuenta), **high** (se anula un control de seguridad), **medium** (se viola una frontera con
alcance limitado o precondiciones), **low**, **informational**.

## 10.2 Hallazgos corregidos

### H1 · medium · El límite de intentos del 2FA se podía esquivar
- **Quién**: alguien que ya conoce la contraseña de la víctima (justo el caso que el 2FA debe frenar).
- **Cómo**: `AuthService.login` ponía `failed_login_attempts = 0` en cuanto la contraseña era
  correcta, *antes* del segundo factor, y los códigos 2FA fallidos solo contaban dentro de cada reto
  (máx. 5). Bastaba con: 4 códigos malos → nuevo login (contador a 0, reto nuevo) → repetir. Los
  intentos solo quedaban limitados por el rate limit por IP; con varias IP, más rápido.
- **Resultado**: adivinar uno de los ~3 códigos válidos entre 1 000 000 sin que la cuenta se bloquee nunca.
- **Corrección**: el contador se reinicia recién al pasar el 2FA, y cada código incorrecto suma al
  bloqueo de la cuenta; una cuenta bloqueada no puede completar el reto.
  `AuthService.login`, `MfaService.completeLogin` → invariante **I6**.

### H2 · medium · Activar el 2FA no pedía la contraseña
- **Quién**: alguien con un access token robado de la víctima (válido 15 min).
- **Cómo**: `POST /2fa/setup` + `POST /2fa/enable {code}` solo exigían el JWT. El atacante podía
  activar *su propia* app autenticadora en la cuenta y llevarse los códigos de recuperación.
- **Resultado**: la víctima ya no puede iniciar sesión (le pide un código que no tiene), y recuperar la
  contraseña no lo arregla porque el 2FA sigue activo.
- **Corrección**: `enable` exige la contraseña actual ("step-up"). `MfaService.enable`, `EnableTotpRequest` → **I9**.

### H3 · low · Contraseñas de más de 72 bytes rompían el login
- **Cómo**: BCrypt solo procesa 72 **bytes**. La política aceptaba hasta 128 caracteres (y en UTF-8
  una `ñ` ocupa 2 bytes). Spring Security rechaza codificar contraseñas más largas → error 500 en
  registro/reseteo, y comportamiento poco claro al compararlas en el login.
- **Corrección**: la política limita a 72 bytes y `PasswordPolicy.fitsBcrypt()` se comprueba antes de
  cada `matches()`. Test: `PasswordPolicyTest.respetaElLimiteDe72BytesDeBcrypt`.

### H4 · low · El tiempo de respuesta revelaba qué correos tienen cuenta
- **Cómo**: "olvidé mi contraseña" y "reenviar verificación" enviaban el correo de forma **síncrona**:
  si el correo existía, la respuesta tardaba lo que tarda el SMTP; si no, era inmediata.
- **Corrección**: los envíos son `@Async` (`MailService`, `@EnableAsync`). Mismo mensaje y mismo tiempo → **I8**.

### H5 · low · Cambiar la contraseña no invalidaba enlaces de recuperación pendientes
- **Corrección**: `PasswordService.applyNewPassword` invalida los `PASSWORD_RESET` activos.

### H6 · medium (parcial) · Kafka acepta mensajes de cualquiera
- **Quién**: cualquier proceso que llegue al broker (`localhost:9092`, la red de Docker, o Kafka UI en
  :8090, que permite *producir* mensajes).
- **Cómo**: el broker no tiene autenticación ni ACL por tópico; un `payment.completed` falso para un
  pedido lo confirmaba sin pago.
- **Mitigación aplicada**: `OrderService.confirm` exige que el monto pagado sea igual al total del
  pedido; si no, lo cancela y registra un error para revisión → **I18**.
- **Pendiente**: un mensaje falso con el monto correcto sigue funcionando. En producción: Kafka con
  **SASL/mTLS y ACL** (solo payment-service escribe en `payment.*`), y Kafka UI con login o fuera de
  la red. Aceptado para el entorno local como **N1** del threat model.

## 10.3 Necesitan validación (dependen del entorno, no del código)

### V1 · ¿Qué IP ve el gateway?
El rate limit usa la IP de origen (`RateLimitConfig`). Si Docker Desktop (o un balanceador delante)
hace que todas las conexiones lleguen con **la misma IP**, todos los clientes comparten una sola
cubeta: un atacante agota las 10 peticiones por minuto y nadie más puede iniciar sesión.
**Cómo comprobarlo**: haz login desde tu PC y desde otro dispositivo de tu red (cambiando el puerto a
`0.0.0.0:8080` temporalmente) y mira los headers `X-RateLimit-Remaining`: si bajan juntos, comparten
cubeta. **Arreglo si pasa**: detrás de un proxy de confianza, resolver la IP con
`XForwardedRemoteAddressResolver.maxTrustedIndex(1)` en el `KeyResolver`.

### V2 · Validación de `iss` y `aud` en los servicios que usan propiedades
auth-service valida `iss` y `aud` con código explícito (`JwtConfig`). Los otros 6 servicios lo hacen
con las propiedades `issuer-uri` + `audiences` de Spring Boot. **Comprobación**: con el stack
arriba, firma un token con otro `aud` (o usa uno de otra app) y verifica que reciba 401. Las
peticiones 1 y 2 de `http/07-pruebas-de-seguridad.http` prueban la firma y `alg: none`.

## 10.4 Riesgos aceptados (documentados en el threat model)
- **N2** Cualquiera puede bloquear la cuenta de otro durante 15 min con 5 contraseñas malas, y el 423
  confirma que la cuenta existe. Es el precio del bloqueo por intentos.
- **N3** Tras el logout, el access token sirve hasta 15 min. Opciones en `04-seguridad-y-login.md` §4.11.
- El refresh token viaja en el JSON (para clientes `.http`/Postman). Para un frontend web: cookie
  `HttpOnly; Secure; SameSite=Strict` (§4.9).
- Sin TLS en local (§4.18).

## 10.5 Controles verificados sin hallazgo

| Control | Dónde |
|---|---|
| Solo RS256: `NimbusJwtDecoder.withPublicKey` / `withJwkSetUri` rechazan `alg: none` y HS256 firmado con la llave pública | `JwtConfig`, resource servers |
| Rotación de refresh tokens con `FOR UPDATE`, revocación de familia y `noRollbackFor` (también en el método exterior) | `RefreshTokenService.rotate`, `AuthService.refresh` |
| Tokens de correo: 256 bits, SHA-256, un solo uso, vencen, se invalidan los anteriores, `FOR UPDATE` | `OneTimeTokenService` |
| TOTP: anti-replay por paso, comparación en tiempo constante, ventana ±1 | `TotpService.verify` |
| Secreto TOTP: AES-256-GCM con IV aleatorio y AAD = id de usuario | `SecretCipher` |
| Los enlaces de correo usan `PUBLIC_BASE_URL` de la configuración, no el header `Host` (sin "host header injection") | `MailService` |
| `X-Forwarded-For`: se toma el último valor (el que agrega el gateway) | `ClientInfo` |
| Pedidos ajenos → 404; precio desde catálogo; `email_verified` obligatorio | `OrderService.get`, `OrderPlacementService` |
| Rutas de ADMIN protegidas en cada servicio, no solo en el gateway | `*/SecurityConfig` |
| SQL siempre parametrizado (JPA, `@Query` con parámetros, `psql -v` en el script de bases) | repositorios, `01-create-databases.sh` |
| Actuator: solo `health` e `info`, y el gateway no enruta `/actuator` de los servicios | `application.yml` |
| Secretos fuera del código (`.env` en `.gitignore`); el servicio no arranca si faltan | `application.yml`, `docker-compose.yml` |
| Puertos en `127.0.0.1`; auth-service sin puerto publicado en modo Docker; contenedores sin root | `docker-compose.yml`, `service.Dockerfile` |

## 10.6 Siguiente paso: la auditoría completa

Esta revisión cubre las partes de mayor riesgo, no todo el código. La auditoría completa de la skill
(revisión por unidades con un revisor independiente por cada ~12 archivos, segunda verificación de
cada hallazgo, pasada de ciclo de vida de tokens y sesiones) se estimó en **~40 agentes y ~45 min**
(núcleo) o **~75 agentes y ~1.5 h** (completa). Para correrla después con Claude Code en este repo:

```bash
node .claude/skills/security-audit/advise.cjs --repo .
```

y seguir el plan que imprime (`UNIT-REVIEW.md` → *Quick start*). Usa este `THREAT-MODEL.md` como guía.
