# 4. Seguridad y login (a detalle)

## 4.1 La respuesta corta: ¿cómo se autentica?

**Contra nuestra propia base de datos.** No hay Google, ni Keycloak, ni ningún proveedor externo.

1. `auth-service` busca el usuario en **`auth_db.users`** por correo.
2. Compara la contraseña enviada con el **hash BCrypt** guardado (`password_hash`).
3. Si coincide (y no hay bloqueo, y si tiene 2FA también acierta el código), **emite sus propios
   tokens**: un JWT firmado con **su llave privada RSA** y un refresh token aleatorio.
4. Los **demás servicios nunca consultan `auth_db`** ni llaman a auth-service por cada petición:
   verifican la **firma** del JWT con la **llave pública** que auth-service publica en
   `/.well-known/jwks.json`. Una firma válida prueba que el token lo emitió auth-service y que nadie
   lo modificó.

```mermaid
flowchart LR
    U([Usuario]) -- "correo + contraseña" --> AS[auth-service]
    AS -- "SELECT + BCrypt.matches" --> DB[(auth_db)]
    AS -- "JWT firmado con llave PRIVADA" --> U
    U -- "Authorization: Bearer JWT" --> GW[gateway / order / catalog ...]
    GW -. "descarga UNA vez la llave PÚBLICA" .-> JWKS["/.well-known/jwks.json"]
    GW -- "verifica firma localmente" --> GW
```

Esta es la diferencia clave con NKT Music: allí el JWT se firmaba con un **secreto compartido**
(HS256). Aquí se firma con **RSA** (RS256): los servicios pueden verificar tokens pero **no
fabricarlos**. Si alguien hackea catalog-service, no puede crearse un token de ADMIN.

## 4.2 Tecnologías que intervienen

| Tecnología | Rol | Dónde |
|---|---|---|
| **Spring Security 7** | Cadena de filtros, autorización por rutas y roles | `*/config/SecurityConfig.java` |
| **Spring Security OAuth2 Resource Server** | Leer `Authorization: Bearer`, validar el JWT, convertir claims en roles | todos los servicios |
| **Nimbus JOSE + JWT** | Librería que firma (`NimbusJwtEncoder`) y verifica (`NimbusJwtDecoder`) JWT, y arma el JWKS | `JwtConfig.java`, `RsaKeyManager.java` |
| **BCrypt** (`DelegatingPasswordEncoder`) | Hash lento con sal para contraseñas | `SecurityConfig.passwordEncoder()` |
| **Java Cryptography (JCA)** | `SecureRandom`, SHA-256, HMAC-SHA1 (TOTP), AES-GCM, RSA 3072 | `SecureTokens`, `TotpService`, `SecretCipher` |
| **commons-codec (Base32)** | Codificar el secreto TOTP para las apps de autenticación | `TotpService.java` |
| **Spring Mail + Mailpit** | Enviar enlaces de verificación y códigos de recuperación | `MailService.java` |
| **Spring Cloud Gateway + Redis** | Rate limiting por IP (token bucket) | `api-gateway/application.yml` |
| **PostgreSQL + Flyway** | Guardar usuarios, sesiones y tokens (todos hasheados) | `V1__auth_schema.sql` |
| **Spring Data JPA** | Repositorios, bloqueos `FOR UPDATE` | `*Repository.java` |

## 4.3 Mapa de clases de auth-service

```text
pe.kiosko.auth
├── config/
│   ├── SecurityConfig        ← qué rutas son públicas, PasswordEncoder (BCrypt)
│   ├── JwtConfig             ← JwtEncoder (firma) y JwtDecoder (verifica)
│   ├── AuthProperties        ← kiosko.auth.* del application.yml (TTLs, intentos...)
│   └── TimeConfig            ← Clock inyectable
├── keys/RsaKeyManager        ← carga o genera el par de llaves RSA, calcula el "kid"
├── auth/
│   ├── AuthController        ← /register /login /login/2fa /refresh /logout /logout-all /me
│   ├── AuthService           ← lógica de registro, login, bloqueo, refresh
│   └── AuthDtos              ← JSON de entrada y salida
├── token/
│   ├── AccessTokenService    ← arma y firma el JWT
│   ├── RefreshTokenService   ← crea, ROTA y revoca refresh tokens; detecta reuso
│   ├── RefreshToken(+Repo)   ← tabla refresh_tokens
│   ├── TokenIssuer           ← junta access + refresh en una respuesta
│   └── JwksController        ← GET /.well-known/jwks.json
├── mfa/
│   ├── TotpService           ← algoritmo RFC 6238 implementado a mano
│   ├── SecretCipher          ← AES-256-GCM para guardar el secreto TOTP
│   ├── MfaService            ← setup / enable / disable / completar login
│   ├── MfaChallenge(+Repo)   ← "ya pasó la contraseña, falta el código"
│   └── RecoveryCode(+Repo)   ← códigos de recuperación de un solo uso
├── email/                    ← tokens de un solo uso, verificación, envío de correos
├── password/                 ← política, olvidé/reseteo/cambio de contraseña
├── admin/AdminController     ← listar usuarios, desbloquear (ROLE_ADMIN)
├── user/                     ← entidad User, Role, repositorio, AdminBootstrap
├── common/                   ← SecureTokens, ApiException, manejo de errores, ClientInfo
└── maintenance/TokenCleanupJob ← borra tokens vencidos cada noche
```

## 4.4 Contraseñas: cómo se guardan

### Hash, no cifrado
- **Cifrar** es reversible (con la llave recuperas el original). **Hashear** no lo es.
- Para una contraseña **nunca** necesitamos el original: solo comprobar si lo que escribiste genera
  el mismo hash. Por eso se hashea.

### Por qué BCrypt y no SHA-256
SHA-256 es **rápido**: una GPU prueba miles de millones por segundo. Si roban `auth_db`, adivinan las
contraseñas débiles en minutos. **BCrypt** es lento a propósito (factor de costo 10 → ~100 ms) y
mete una **sal** aleatoria en cada hash: la misma contraseña produce hashes distintos para dos
usuarios, así no sirven las "tablas arcoíris".

Así se ve en la base:

```text
password_hash = {bcrypt}$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy
                 └──┬──┘ └┬┘└┬┘└────────── sal (22) ──────┘└──────── hash (31) ──────┘
              algoritmo  versión costo
```

El prefijo `{bcrypt}` lo pone `DelegatingPasswordEncoder` (`SecurityConfig.passwordEncoder()`). Si
mañana subes el costo o cambias a Argon2, `passwordEncoder.upgradeEncoding(hash)` devuelve `true`
para los hashes viejos y `AuthService.login` los **recalcula** en el siguiente login exitoso (es el
único momento en que tenemos la contraseña en claro).

### Política (`PasswordPolicy.java`, basada en NIST SP 800-63B)
- Mínimo 10 caracteres (la longitud pesa más que los símbolos; se permiten frases) y máximo
  **72 bytes**. BCrypt solo usa los primeros 72 bytes, y en UTF-8 una `ñ` o una `á` ocupan 2:
  una contraseña de 67 letras con tildes puede pasarse. `PasswordPolicy.fitsBcrypt()` se comprueba
  antes de cada `passwordEncoder.matches()` (si no, Spring Security lanzaría una excepción → 500).
- No puede estar en una lista de contraseñas comunes, ni ser repetitiva (`aaaaaaaaaa`), ni contener
  la parte local de tu correo.
- **No** exigimos "una mayúscula y un símbolo": produce `Password1!`, fácil de adivinar.

## 4.5 Registro

```mermaid
sequenceDiagram
    autonumber
    actor U as Usuario
    participant A as AuthController
    participant S as AuthService
    participant DB as auth_db
    participant M as MailService → Mailpit
    U->>A: POST /api/auth/register {email, password, fullName}
    A->>A: @Valid (formato de correo, 10..128 caracteres)
    A->>S: register(request)
    S->>S: normaliza correo (trim + minúsculas)
    S->>S: PasswordPolicy.validate
    S->>S: hash = BCrypt(password)  (antes de mirar la BD)
    S->>DB: SELECT * FROM users WHERE email = ?
    alt el correo YA existe
        S->>M: "alguien intentó registrarse con tu correo"
    else correo nuevo
        S->>DB: INSERT INTO users (… email_verified = false, role = CUSTOMER)
        S->>DB: INSERT INTO one_time_tokens (purpose = EMAIL_VERIFICATION, token_hash = SHA-256(token))
        S->>M: enlace …/verify-email?token=<token en claro>
    end
    A-->>U: 202 "Si el correo es válido, recibirás un enlace"
```

**Anti-enumeración**: la respuesta es idéntica exista o no el correo. Si respondiéramos "ese correo
ya está registrado", cualquiera podría descubrir si una persona tiene cuenta. Calculamos el hash
BCrypt **antes** de consultar la base para que ambos caminos tarden lo mismo, y los correos se envían
con `@Async` (en otro hilo) para que el tiempo del SMTP no delate cuándo sí se envió uno.

## 4.6 Verificación de correo (tokens de un solo uso)

El mismo patrón sirve para la verificación de correo y para recuperar la contraseña (`OneTimeTokenService`):

1. `SecureTokens.generate()` → 32 bytes de `SecureRandom` en Base64URL (43 caracteres, 256 bits de azar).
2. En `one_time_tokens` se guarda **solo `SHA-256(token)`**. El token en claro va únicamente en el correo.
3. Al hacer clic: `GET /api/auth/verify-email?token=…` → se hashea lo recibido y se busca con
   `SELECT … FOR UPDATE` (dos clics simultáneos no lo consumen dos veces).
4. Tres condiciones: existe, `expires_at` > ahora (24 h) y `used_at` es NULL. Luego se marca `used_at`.
5. `users.email_verified = true`.

> ¿Por qué aquí basta SHA-256 y para contraseñas no? Porque el token tiene **256 bits de azar**:
> probar todas las combinaciones es imposible aunque SHA-256 sea rápido. Las contraseñas humanas, en
> cambio, son adivinables.

El JWT lleva el claim `email_verified`. **order-service no deja comprar** si es `false`
(`OrderPlacementService`). Ojo: el claim se actualiza en el **siguiente** token (login o refresh).

## 4.7 Login, paso a paso

Archivo: `auth-service/.../auth/AuthService.java`, método `login`.

```mermaid
sequenceDiagram
    autonumber
    actor U as Usuario
    participant GW as Gateway
    participant S as AuthService
    participant DB as auth_db
    U->>GW: POST /api/auth/login {email, password}
    GW->>GW: rate limit por IP (Redis): ¿quedan fichas?
    GW->>S: reenvía
    S->>DB: SELECT * FROM users WHERE email = ?
    alt no existe
        S->>S: BCrypt.matches(password, hashFalso)  ← mismo tiempo
        S-->>U: 401 INVALID_CREDENTIALS
    else locked_until > ahora
        S-->>U: 423 ACCOUNT_LOCKED (ni se revisa la contraseña)
    else contraseña incorrecta
        S->>DB: UPDATE users SET failed_login_attempts = n+1 (o locked_until = ahora+15min)
        S-->>U: 401 INVALID_CREDENTIALS (mismo mensaje que "no existe")
    else correcta y SIN 2FA
        S->>DB: UPDATE users SET failed_login_attempts = 0 (con 2FA, recién tras el código)
        S->>DB: INSERT INTO refresh_tokens (token_hash, family_id nuevo, auth_methods = 'pwd')
        S-->>U: 200 {accessToken (JWT), refreshToken, expiresIn: 900}
    else correcta y CON 2FA
        S->>DB: INSERT INTO mfa_challenges (token_hash, expires_at = ahora+5min)
        S-->>U: 200 {mfaRequired: true, mfaToken}
    end
```

### Detalle 1: el hash falso (timing attack)
Si el correo no existe y respondiéramos de inmediato, la respuesta tardaría ~1 ms; si existe, ~100 ms
(lo que tarda BCrypt). Midiendo tiempos, un atacante sabría qué correos tienen cuenta. Por eso
`AuthService` compara contra `dummyHash` (calculado una vez en el constructor) y ambos caminos tardan igual.

### Detalle 2: bloqueo por intentos y el truco de `noRollbackFor`

```mermaid
stateDiagram-v2
    [*] --> Normal
    Normal --> Normal: contraseña mala (intentos 1..4)
    Normal --> Bloqueado: 5to intento fallido / locked_until = ahora + 15 min, correo de aviso
    Bloqueado --> Bloqueado: cualquier intento → 423 (ni se revisa la contraseña)
    Bloqueado --> Normal: pasan 15 min
    Bloqueado --> Normal: recupera su contraseña por correo
    Bloqueado --> Normal: un ADMIN lo desbloquea
    Normal --> Normal: login correcto (intentos = 0)
```

El método está anotado así:

```java
@Transactional(noRollbackFor = ApiException.class)
public LoginResponse login(LoginRequest request, ClientInfo client) {
    ...
    if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
        user.registerFailedLogin(...);          // failed_login_attempts++
        throw ApiException.invalidCredentials(); // ← ¡excepción!
    }
```

Por defecto, `@Transactional` hace **rollback** cuando sale una `RuntimeException`. Si no pusiéramos
`noRollbackFor`, el `failed_login_attempts++` se desharía cada vez y **el bloqueo jamás se activaría**.
Es un bug clásico y silencioso: el código "se ve bien" pero no funciona.

### Detalle 3: el contador no se reinicia hasta pasar el 2FA
Si el usuario tiene 2FA, una contraseña correcta **no** pone `failed_login_attempts` en 0: eso
ocurre recién cuando el código también es correcto (`MfaService.completeLogin`). Y cada código 2FA
incorrecto **suma** a ese mismo contador. Sin esto, alguien que sabe la contraseña podría probar 4
códigos, volver a hacer login (contador a 0) y repetir sin fin hasta adivinar uno de los 6 dígitos.
(La revisión de seguridad encontró exactamente este hueco: ver [10](10-auditoria-de-seguridad.md).)

### Detalle 4: no hay `save()`
`user.registerFailedLogin(...)` solo cambia el objeto Java. Como `user` se leyó de la base **dentro
de la transacción**, Hibernate lo vigila ("entidad gestionada") y al hacer commit genera el `UPDATE`
solo. Se llama **dirty checking**.

## 4.8 El JWT por dentro

Un JWT son tres partes Base64URL separadas por puntos: `HEADER.PAYLOAD.FIRMA`. Decodificado:

```json
// HEADER
{ "alg": "RS256", "kid": "Q2xZ4n0w8Hh0w3B1L0g2b0y8x9c1v7k3m5n6p8q0r2s" }

// PAYLOAD (claims)
{
  "iss": "https://auth.kiosko.pe",
  "sub": "a7c4e2d1-5b8f-4c3a-9e6d-1f2a3b4c5d6e",
  "aud": ["kiosko-api"],
  "iat": 1766199100,
  "exp": 1766200000,
  "jti": "0f9e8d7c-6b5a-4938-8271-605f4e3d2c1b",
  "email": "ana@kiosko.test",
  "email_verified": true,
  "roles": ["CUSTOMER"],
  "amr": ["pwd"]
}

// FIRMA = RSA-SHA256( base64url(header) + "." + base64url(payload), llavePrivada )
```

| Claim | Significado | Quién lo usa |
|---|---|---|
| `iss` (issuer) | Quién lo emitió | Todos validan que sea `https://auth.kiosko.pe` |
| `sub` (subject) | Id del usuario | order-service (dueño del pedido), `/me` |
| `aud` (audience) | Para quién es | Todos exigen `kiosko-api` (un token para otra app no sirve aquí) |
| `iat` / `exp` | Emitido / vence | Validación automática (15 min de vida) |
| `jti` | Id único del token | Base para una lista negra (ver 4.11) |
| `email`, `email_verified` | Datos del usuario | order-service y notification-service |
| `roles` | Permisos | Se convierten en `ROLE_CUSTOMER` / `ROLE_ADMIN` |
| `amr` | Cómo se autenticó (`pwd`, `otp`) | Un servicio podría exigir `otp` para algo delicado |

**El payload NO está cifrado**, solo firmado. Pega un token en https://jwt.io y lo leerás entero.
Por eso nunca va nada secreto en un JWT.

### Cómo lo emite `AccessTokenService`

```java
JwtClaimsSet claims = JwtClaimsSet.builder()
        .issuer(properties.issuer())
        .subject(user.getId().toString())
        .audience(List.of(properties.audience()))
        .issuedAt(now)
        .expiresAt(now.plus(properties.accessTokenTtl()))   // 15 min
        .id(UUID.randomUUID().toString())
        .claim("email", user.getEmail())
        .claim("roles", List.of(user.getRole().name()))
        ...
JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(kid).build();
String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
```

### Cómo lo valida cada servicio
Con estas propiedades (ej. `order-service/application.yml`), Spring Boot arma un `NimbusJwtDecoder`:

```yaml
spring.security.oauth2.resourceserver.jwt:
  jwk-set-uri: http://auth-service:8081/.well-known/jwks.json   # de dónde sacar la llave pública
  issuer-uri: https://auth.kiosko.pe                            # solo para validar "iss"
  audiences: kiosko-api                                         # validar "aud"
  authorities-claim-name: roles                                 # claim con los permisos
  authority-prefix: "ROLE_"                                     # roles → ROLE_xxx
```

Por cada petición: (1) busca la llave por `kid` en su caché, (2) verifica la firma, (3) comprueba
`exp`/`nbf`, `iss` y `aud`, (4) crea un `JwtAuthenticationToken` con las autoridades. Si algo falla →
**401** con el header `WWW-Authenticate: Bearer error="invalid_token"`.

### Las llaves (`RsaKeyManager`)
- Al arrancar, si existen `jwt-private.pem` y `jwt-public.pem` en `kiosko.auth.keys-directory`, las
  lee; si no, genera un par **RSA de 3072 bits** y lo guarda (en Docker, en el volumen `authkeys`).
- `kid` = huella SHA-256 de la llave pública (RFC 7638).
- **Rotación** (no implementada, buen ejercicio): generar una llave nueva, publicar **ambas** en el
  JWKS, firmar con la nueva y retirar la vieja cuando venzan los tokens firmados con ella (15 min).
  Gracias al `kid`, los verificadores saben cuál usar.

## 4.9 Access token vs refresh token

| | Access token | Refresh token |
|---|---|---|
| Formato | JWT firmado (lleva datos) | Cadena aleatoria opaca (no significa nada) |
| Vida | **15 minutos** | **7 días** |
| Se envía a | Todos los servicios, en cada petición | Solo a `POST /api/auth/refresh` |
| Se valida | Localmente, con la firma | Buscando su hash en `refresh_tokens` |
| ¿Se puede revocar al instante? | No (hasta que venza) | Sí (`revoked_at`) |
| Si lo roban | Sirve ≤ 15 min | Lo detecta la rotación (4.10) |

La combinación da lo mejor de ambos: validación rápida sin base de datos en cada petición, y aun así
control para cerrar sesiones.

**¿Dónde guarda el cliente los tokens?** En una app móvil, en el almacenamiento seguro del sistema
(Keychain / Keystore). En un frontend web, lo recomendado es el refresh token en una **cookie
`HttpOnly; Secure; SameSite=Strict`** (JavaScript no puede leerla, así un XSS no la roba) y el access
token solo en memoria. Este proyecto devuelve ambos en el JSON porque los clientes son `.http` y
Postman; está anotado como mejora en la auditoría.

## 4.10 Refresh con rotación y detección de reuso

```mermaid
sequenceDiagram
    autonumber
    actor U as Usuario legítimo
    actor X as Atacante (copió R1)
    participant S as RefreshTokenService
    participant DB as refresh_tokens
    Note over DB: login → R1 (familia F)
    U->>S: refresh(R1)
    S->>DB: SELECT … WHERE token_hash = SHA256(R1) FOR UPDATE
    S->>DB: INSERT R2 (familia F) y UPDATE R1 (revoked_at, replaced_by = R2)
    S-->>U: access nuevo + R2
    X->>S: refresh(R1)  ← token ya revocado
    S->>DB: UPDATE refresh_tokens SET revoked_at = now WHERE family_id = F
    S-->>X: 401 INVALID_TOKEN
    U->>S: refresh(R2)
    S-->>U: 401 (R2 también quedó revocado → debe volver a iniciar sesión)
```

- Cada refresh **revoca** el token usado y entrega uno nuevo de la **misma familia** (`family_id`).
- Un refresh token revocado que vuelve a aparecer significa que **alguien tiene una copia**. Como no
  sabemos si quien lo presenta es la víctima o el ladrón, **revocamos la familia entera**: ambos
  pierden la sesión y el usuario real vuelve a entrar con su contraseña (y 2FA).
- `@Lock(PESSIMISTIC_WRITE)` en `findByTokenHash`: dos refresh simultáneos con el mismo token no
  pueden ganar los dos.
- Otra vez `noRollbackFor = ApiException.class`: la revocación de la familia debe **guardarse** aunque
  después lancemos el 401. (Y también en `AuthService.refresh`, porque la transacción exterior
  también haría rollback.)
- El `amr` del login original se guarda en `refresh_tokens.auth_methods` y se hereda al rotar: si
  entraste con 2FA, los access tokens renovados siguen diciendo `["pwd","otp"]`.
- Los datos del usuario (rol, `email_verified`) se leen **frescos** de la base en cada refresh.

Pruébalo: `http/02-login-refresh-logout.http`, pasos 5 a 7.

## 4.11 Logout

- `POST /logout {refreshToken}` → revoca la familia de ese token (cierra **esta** sesión).
- `POST /logout-all` (con JWT) → revoca **todos** los refresh tokens del usuario. También ocurre
  automáticamente al cambiar o recuperar la contraseña.

**¿Y el access token?** Sigue siendo válido hasta que vence (máx. 15 min): una firma no se puede
"deshacer". Opciones si necesitas cortar al instante:
1. Vida más corta (5 min) — más refresh, más carga en auth-service.
2. **Lista negra** de `jti` en Redis, consultada por el gateway, con TTL = lo que le queda al token.
3. Un `token_version` en el usuario, incluido en el JWT y comparado en cada petición (pierde la
   ventaja de no consultar nada).

## 4.12 Verificación en dos pasos (2FA con TOTP)

### Idea
Algo que **sabes** (contraseña) + algo que **tienes** (tu celular). Aunque roben tu contraseña, sin
el celular no entran.

### Activación

```mermaid
sequenceDiagram
    autonumber
    actor U as Usuario (con JWT)
    participant M as MfaService
    participant C as SecretCipher (AES-GCM)
    participant DB as users
    participant APP as App autenticadora
    U->>M: POST /2fa/setup
    M->>M: secreto = 20 bytes aleatorios → Base32 (32 caracteres)
    M->>C: cifrar(secreto, aad = userId)
    M->>DB: UPDATE users SET totp_secret_encrypted = …, totp_enabled = false
    M-->>U: {secret, otpauthUri}
    U->>APP: agrega la cuenta con el secreto
    APP-->>U: muestra 492039 (cambia cada 30 s)
    U->>M: POST /2fa/enable {password, code: "492039"}
    M->>M: BCrypt.matches(password) ← step-up
    M->>C: descifrar
    M->>M: TotpService.verify → paso de tiempo que coincidió
    M->>DB: totp_enabled = true, totp_last_used_step = paso
    M->>DB: INSERT 8 recovery_codes (SHA-256 de cada uno)
    M-->>U: {recoveryCodes: ["ABCD-EFGH", …]}  ← solo esta vez
```

El paso `enable` existe para comprobar que configuraste bien la app **antes** de exigirte el código;
si no, te quedarías fuera de tu propia cuenta. Además pide la **contraseña actual** ("step-up"): con
un access token robado (15 min), un atacante podría activar *su* app en tu cuenta, quedarse con los
códigos de recuperación y dejarte afuera. Con la contraseña, el token solo no alcanza.

### Login con 2FA

```mermaid
sequenceDiagram
    autonumber
    actor U as Usuario
    participant A as AuthService
    participant M as MfaService
    participant DB as auth_db
    U->>A: POST /login {email, password}
    A->>A: contraseña OK, totp_enabled = true
    A->>DB: INSERT mfa_challenges (SHA-256(mfaToken), 5 min, attempts = 0)
    A-->>U: {mfaRequired: true, mfaToken}
    U->>M: POST /login/2fa {mfaToken, code}
    M->>DB: SELECT … FROM mfa_challenges WHERE token_hash = ? FOR UPDATE
    alt vencido, usado o attempts ≥ 5
        M-->>U: 401 INVALID_TOKEN
    else cuenta bloqueada
        M-->>U: 423 ACCOUNT_LOCKED
    else código incorrecto
        M->>DB: attempts + 1 y failed_login_attempts + 1 (noRollbackFor)
        M-->>U: 401 INVALID_MFA_CODE
    else código correcto
        M->>DB: used_at = now, totp_last_used_step = paso
        M-->>U: tokens con amr = ["pwd","otp"]
    end
```

El `mfaToken` es la prueba de que **ya pasaste la contraseña**; sin él, `/login/2fa` no sirve de nada.
Dos límites impiden probar el millón de códigos posibles: 5 intentos por reto **y** el contador de
la cuenta (5 fallos entre contraseña y códigos → bloqueo de 15 minutos).

### El algoritmo TOTP (RFC 6238), con números reales

`TotpService.generateCode`, con el secreto de prueba del RFC (`"12345678901234567890"`) y la hora
Unix `1234567890`:

```text
1. step   = 1234567890 / 30 = 41152263                       (cambia cada 30 s)
2. msg    = step como 8 bytes = 00 00 00 00 02 73 EF 07
3. hmac   = HMAC-SHA1(secreto, msg) = 20 bytes
4. offset = último byte del hmac & 0x0F = 3                    (un número de 0 a 15)
5. num    = 4 bytes del hmac desde la posición 3, sin el bit de signo = 689005924
6. código = num % 1.000.000 = 005924      (el RFC usa 8 dígitos: num % 100.000.000 = 89005924)
```

`TotpServiceTest` comprueba estos valores con los vectores oficiales del RFC: si coinciden, el código
es compatible con Google Authenticator, Authy y Microsoft Authenticator.

Detalles de `verify`:
- **Ventana ±1**: acepta el paso anterior y el siguiente (±30 s) por si el reloj del celular está desfasado.
- **Anti-replay**: guarda `totp_last_used_step`; un código ya aceptado no vuelve a servir (alguien que
  lo vio por encima de tu hombro no puede reusarlo en esos 30 s).
- **Comparación en tiempo constante** (`MessageDigest.isEqual`): no revela cuántos dígitos acertaste.

### ¿Por qué el secreto TOTP se CIFRA y la contraseña se HASHEA?
Para verificar un código necesitamos el **secreto original** (es la llave del HMAC): un hash no sirve.
Lo ciframos con **AES-256-GCM** (`SecretCipher`) usando una llave que **no está en la base**
(`TOTP_ENCRYPTION_KEY` en `.env`). Si roban solo la base, los secretos son ilegibles.
- GCM es cifrado **autenticado**: si alguien altera un byte, el descifrado falla.
- **IV aleatorio** de 12 bytes en cada cifrado (nunca se repite con la misma llave).
- **AAD = id del usuario**: si alguien copia el secreto cifrado de una fila a otra, no descifra.

### Códigos de recuperación
8 códigos `ABCD-EFGH` (40 bits de azar cada uno), guardados como SHA-256, **un solo uso**. Sirven en
`/login/2fa` en lugar del código de 6 dígitos si pierdes el celular. Desactivar el 2FA exige
**contraseña + código válido**.

## 4.13 Recuperar y cambiar contraseña

- `POST /password/forgot {email}` → **202 siempre**. Si existe: token de un solo uso (30 min, se
  invalidan los anteriores) enviado por correo.
- `POST /password/reset {token, newPassword}` → valida token, aplica la política, guarda el hash
  nuevo, **revoca todas las sesiones** (refresh tokens), invalida otros enlaces de recuperación
  pendientes y **desbloquea** la cuenta (quien controla el correo es el dueño). Llega un correo
  "tu contraseña cambió". El 2FA **sigue activo**: recuperar la contraseña no salta el segundo factor.
- `POST /password/change` (con JWT) → exige la **contraseña actual**: si alguien encuentra tu sesión
  abierta no puede quedarse con la cuenta.

## 4.14 Autorización: quién puede hacer qué

Autenticación = **quién eres**. Autorización = **qué puedes hacer**. Se aplica en tres niveles:

| Nivel | Ejemplo | Dónde |
|---|---|---|
| **Gateway** (grueso) | `/api/orders/**` exige estar autenticado | `api-gateway/.../SecurityConfig` |
| **Servicio por ruta/rol** | `POST /api/products` → `hasRole("ADMIN")` | `catalog-service/.../SecurityConfig` |
| **Por dato** | Solo el dueño ve su pedido; a otro le respondemos **404** (no 403, para no confirmar que existe) | `OrderService.get` |
| **Regla de negocio** | Sin `email_verified` no se compra → **403** | `OrderPlacementService` |

**Defensa en profundidad**: cada servicio revalida el JWT aunque el gateway ya lo hizo. Si alguien
llega a un servicio sin pasar por el gateway (red interna comprometida, un error de configuración),
igual lo frena.

**401 vs 403**: 401 = "no sé quién eres" (falta token o es inválido). 403 = "sé quién eres, pero no
puedes" (eres CUSTOMER en un endpoint de ADMIN).

## 4.15 Rate limiting en el gateway

Rutas protegidas: `/login`, `/login/2fa`, `/register`, `/password/forgot`, `/password/reset`,
`/verify-email/resend`. Algoritmo **token bucket** en Redis, por IP:

```yaml
redis-rate-limiter.replenishRate: 1     # se recarga 1 ficha por segundo
redis-rate-limiter.burstCapacity: 60    # la cubeta guarda hasta 60 fichas
redis-rate-limiter.requestedTokens: 6   # cada petición cuesta 6 fichas
```

→ ráfaga de 60 / 6 = **10 peticiones**, luego **1 cada 6 s** (10 por minuto). Excedido → **429**.

Bloqueo de cuenta y rate limit se complementan: el bloqueo protege **una cuenta** de muchos intentos;
el rate limit protege **al sistema** de una IP que prueba contra muchas cuentas ("password spraying").

## 4.16 Seguridad de la infraestructura

- **Puertos solo en `127.0.0.1`** (`docker-compose.yml`): nadie en tu WiFi llega a tu PostgreSQL o Kafka.
- **auth-service no publica su puerto** en modo Docker: solo se llega por el gateway (no se salta el rate limit).
- **Un usuario de base de datos por servicio**: `order_user` no puede leer `auth_db`.
- **Secretos en `.env`** (fuera de Git), nunca en el código. Los que faltan hacen que el servicio
  **no arranque** (`${AUTH_DB_PASSWORD}` sin valor por defecto).
- **Contenedores sin root** y sin compilador (`docker/service.Dockerfile`, multi-stage).
- **Sin stack traces al cliente**: `ApiExceptionHandler` responde "Error interno" y deja el detalle en el log.
- **CORS** restringido a `http://localhost:5173`, nunca `*`.

## 4.17 Amenazas y defensas

| Ataque | Defensa | Dónde |
|---|---|---|
| Roban la base de datos | BCrypt para contraseñas; SHA-256 para tokens; AES-GCM para secretos 2FA | `SecurityConfig`, `SecureTokens`, `SecretCipher` |
| Fuerza bruta a una cuenta | Bloqueo a los 5 intentos (15 min) + correo de aviso | `User.registerFailedLogin` |
| Muchas cuentas desde una IP | Rate limit 10/min | gateway |
| Saber qué correos tienen cuenta | Mismas respuestas y tiempos (hash falso, 202 en registro/forgot) | `AuthService` |
| Falsificar un JWT de ADMIN | Firma RS256; solo auth-service tiene la llave privada | `RsaKeyManager`, `JwtConfig` |
| `"alg":"none"` o token de otra app | El decoder exige RS256 y valida `iss` y `aud` | `JwtConfig`, resource servers |
| Robar un refresh token | Rotación + detección de reuso → revoca la familia | `RefreshTokenService` |
| Robar un access token | Vida de 15 min | `access-token-ttl` |
| Robar la contraseña | 2FA TOTP | `MfaService` |
| Reusar un código 2FA visto | `totp_last_used_step` | `TotpService.verify` |
| Adivinar el código 2FA | 5 intentos por reto + los fallos suman al bloqueo de la cuenta | `MfaChallenge`, `MfaService.completeLogin` |
| Activar 2FA con un token robado | `enable` exige la contraseña actual | `MfaService.enable` |
| Forjar `payment.completed` en Kafka | order-service exige que el monto coincida con el total | `OrderService.confirm` |
| Enlace de correo interceptado y reusado | Un solo uso, vence, se invalidan los anteriores | `OneTimeTokenService` |
| Secretos en Kafka | Los correos con tokens los manda auth-service directo, no por Kafka | `MailService` |
| Precio manipulado por el cliente | El precio lo pone catalog-service | `OrderPlacementService` |
| Ver pedidos ajenos (IDOR) | Chequeo de dueño, respuesta 404 | `OrderService.get` |
| Falsificar la IP en `X-Forwarded-For` | Se toma el ÚLTIMO valor (el que agrega el gateway) | `ClientInfo` |

## 4.18 Lo que agregarías en producción

1. **HTTPS en todo** (TLS en el gateway; mTLS o service mesh entre servicios).
2. Llaves y secretos en un **gestor de secretos** (Vault, AWS KMS/Secrets Manager), con **rotación**.
3. Comprobar contraseñas contra **Have I Been Pwned** (k-anonymity API).
4. **CAPTCHA** tras varios fallos; alertas por logins desde países o dispositivos nuevos.
5. Refresh token en **cookie HttpOnly** para clientes web; listar y cerrar sesiones por dispositivo.
6. **Passkeys / WebAuthn** como alternativa sin contraseña.
7. **Log de auditoría** de seguridad (login, cambios de contraseña, 2FA) en un almacén aparte.
8. Si necesitas **SSO** o que apps de terceros usen tu login: migrar a un servidor **OAuth2/OIDC**
   estándar (Spring Authorization Server o Keycloak). Lo aprendido aquí (JWT, JWKS, scopes, refresh)
   es exactamente lo que esos servidores hacen por dentro.

## 4.19 Ejercicios para afianzar

1. Implementa la **rotación de llaves**: dos llaves en el JWKS y firma con la más nueva.
2. Agrega una **lista negra de `jti`** en Redis y haz que el gateway la consulte en el logout.
3. Exige `amr` con `"otp"` para `PUT /api/products` (solo admins con 2FA).
4. Devuelve el refresh token en una cookie `HttpOnly` en lugar del JSON.
5. Escribe un test de integración que pruebe el bloqueo a los 5 intentos (pista: Testcontainers).
