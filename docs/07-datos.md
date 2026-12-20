# 7. Datos: las 6 bases

Un solo servidor PostgreSQL, **6 bases y 6 usuarios** (`infra/postgres/init/01-create-databases.sh`).
Cada servicio solo tiene contraseña para la suya. El esquema de cada una lo crea **Flyway** al
arrancar el servicio, desde `src/main/resources/db/migration`.

**Sin llaves foráneas entre bases**: `orders.user_id` apunta a un usuario de `auth_db`, pero la base
no puede verificarlo. La consistencia entre servicios la dan los eventos, no la base de datos.

## auth_db

```mermaid
erDiagram
    users ||--o{ refresh_tokens : "sesiones"
    users ||--o{ one_time_tokens : "enlaces de correo"
    users ||--o{ mfa_challenges : "retos 2FA"
    users ||--o{ recovery_codes : "códigos de respaldo"
    users {
        uuid id PK
        varchar email UK
        varchar password_hash "BCrypt"
        varchar role "CUSTOMER | ADMIN"
        boolean email_verified
        int failed_login_attempts
        timestamptz locked_until
        varchar totp_secret_encrypted "AES-GCM"
        boolean totp_enabled
        bigint totp_last_used_step
    }
    refresh_tokens {
        uuid id PK
        uuid user_id FK
        uuid family_id "un login = una familia"
        varchar token_hash UK "SHA-256"
        varchar auth_methods "pwd | pwd,otp"
        timestamptz expires_at
        timestamptz revoked_at
        uuid replaced_by
    }
    one_time_tokens {
        uuid id PK
        uuid user_id FK
        varchar purpose "EMAIL_VERIFICATION | PASSWORD_RESET"
        varchar token_hash UK
        timestamptz expires_at
        timestamptz used_at
    }
    mfa_challenges {
        uuid id PK
        uuid user_id FK
        varchar token_hash UK
        int attempts
        timestamptz expires_at
        timestamptz used_at
    }
    recovery_codes {
        uuid id PK
        uuid user_id FK
        varchar code_hash
        timestamptz used_at
    }
```

Fíjate: **ninguna columna guarda un secreto en claro**.

## order_db

```mermaid
erDiagram
    orders ||--|{ order_items : contiene
    orders {
        uuid id PK
        uuid user_id "sub del JWT (sin FK)"
        varchar user_email
        varchar status "PENDING | STOCK_RESERVED | CONFIRMED | CANCELLED"
        numeric total
        varchar failure_reason
        bigint version "bloqueo optimista"
    }
    order_items {
        uuid id PK
        uuid order_id FK
        varchar sku
        varchar product_name "copia"
        numeric unit_price "copia"
        int quantity
    }
    outbox_events {
        bigserial id PK
        uuid event_id UK
        varchar topic
        varchar aggregate_id "key de Kafka"
        text payload "JSON"
        timestamptz published_at "NULL = pendiente"
    }
    processed_events {
        uuid event_id PK
        varchar topic
        timestamptz processed_at
    }
```

`inventory_db`, `payment_db` también tienen `outbox_events` y `processed_events`;
`notification_db` solo `processed_events`.

## inventory_db

```mermaid
erDiagram
    stock_items ||--o{ reservations : reserva
    stock_items {
        varchar sku PK
        int available
        int reserved
    }
    reservations {
        uuid id PK
        uuid order_id
        varchar sku FK
        int quantity
        varchar status "RESERVED | COMMITTED | RELEASED"
    }
```

## catalog_db, payment_db, notification_db

```mermaid
erDiagram
    products {
        uuid id PK
        varchar sku UK
        varchar name
        numeric price "NUMERIC(12,2)"
        varchar currency
        boolean active
    }
    payments {
        uuid id PK
        uuid order_id UK "no cobrar dos veces"
        uuid user_id
        numeric amount
        varchar status "COMPLETED | FAILED"
        varchar failure_reason
    }
    notifications {
        uuid id PK
        uuid order_id
        varchar recipient
        varchar type
        varchar subject
        text body
    }
```

## Tipos elegidos y por qué

| Tipo | Uso | Motivo |
|---|---|---|
| `UUID` | ids | Se generan en Java sin consultar la base; únicos entre servicios; no revelan cuántos pedidos hay (un id 1, 2, 3 sí) |
| `NUMERIC(12,2)` + `BigDecimal` | dinero | Exacto. `double` da `0.1 + 0.2 = 0.30000000000000004` |
| `TIMESTAMPTZ` + `Instant` | fechas | Guarda el instante absoluto (UTC); sin líos de zona horaria |
| `VARCHAR` + `@Enumerated(STRING)` | estados | Guarda el nombre (`'CONFIRMED'`), no un número frágil |
| `BIGSERIAL` | `outbox_events.id` | Creciente: publica en el orden en que se escribió |

## Consultar las bases

```bash
docker compose exec postgres psql -U kiosko_admin -d order_db
```
```sql
\dt                                                     -- listar tablas
select id, status, total, failure_reason from orders order by created_at desc limit 5;
select topic, published_at from outbox_events order by id desc limit 5;
\c inventory_db
select * from stock_items;
```
