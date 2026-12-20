# auth-service (puerto 8081)

**Qué hace**: identidad. Es el único que conoce contraseñas y el único con la **llave privada** que
firma los JWT. Explicación completa del flujo en [04-seguridad-y-login.md](../04-seguridad-y-login.md).

## Endpoints (`/api/auth`)

| Método y ruta | Acceso | Qué hace | Respuesta |
|---|---|---|---|
| `POST /register` | público | Crea usuario CUSTOMER sin verificar, envía enlace | 202 |
| `GET /verify-email?token=` | público | Marca `email_verified = true` | 200 |
| `POST /verify-email/resend` | público | Reenvía el enlace | 202 |
| `POST /login` | público | Contraseña → tokens, o `mfaRequired` | 200 / 401 / 423 |
| `POST /login/2fa` | público (con `mfaToken`) | Código TOTP o de recuperación → tokens | 200 / 401 |
| `POST /refresh` | público (con refresh token) | Rota el refresh token | 200 / 401 |
| `POST /logout` | público (con refresh token) | Revoca la sesión | 204 |
| `POST /logout-all` | JWT | Revoca todas las sesiones | 204 |
| `GET /me` | JWT | Perfil | 200 |
| `POST /password/forgot` | público | Envía código de recuperación | 202 |
| `POST /password/reset` | público (con código) | Nueva contraseña, cierra sesiones | 204 |
| `POST /password/change` | JWT | Cambia contraseña (pide la actual) | 204 |
| `POST /2fa/setup` | JWT | Genera secreto TOTP | 200 |
| `POST /2fa/enable` | JWT + contraseña | Activa 2FA → códigos de recuperación | 200 |
| `POST /2fa/disable` | JWT | Desactiva (contraseña + código) | 204 |
| `GET /admin/users` | ADMIN | Lista usuarios | 200 |
| `POST /admin/users/{id}/unlock` | ADMIN | Desbloquea | 204 |
| `GET /.well-known/jwks.json` | público | Llave pública | 200 |

## Tablas (`auth_db`)
`users`, `refresh_tokens`, `one_time_tokens`, `mfa_challenges`, `recovery_codes`. Detalle en
[07-datos.md](../07-datos.md).

## Eventos
Ninguno. Los correos de seguridad los envía directo por SMTP (llevan secretos: no deben quedar en Kafka).

## Clases
Ver el mapa en [04 · 4.3](../04-seguridad-y-login.md#43-mapa-de-clases-de-auth-service).

## Configuración clave (`application.yml` → `kiosko.auth`)

| Propiedad | Valor | Efecto |
|---|---|---|
| `access-token-ttl` | 15m | vida del JWT |
| `refresh-token-ttl` | 7d | vida del refresh token |
| `max-failed-logins` / `lockout-duration` | 5 / 15m | bloqueo |
| `mfa-challenge-ttl` / `max-mfa-attempts` | 5m / 5 | reto 2FA |
| `email-verification-ttl` / `password-reset-ttl` | 24h / 30m | enlaces de correo |
| `keys-directory` | `./.keys` (Docker: `/data/keys`) | llaves RSA |
| `totp-encryption-key` | `${TOTP_ENCRYPTION_KEY}` | llave AES de los secretos 2FA |
