-- Esquema de payment_db
CREATE TABLE payments (
    id              UUID          PRIMARY KEY,
    order_id        UUID          NOT NULL UNIQUE,   -- UNIQUE: un pedido no se puede cobrar 2 veces
    user_id         UUID          NOT NULL,
    amount          NUMERIC(12,2) NOT NULL,
    currency        VARCHAR(3)    NOT NULL,
    status          VARCHAR(20)   NOT NULL,          -- COMPLETED | FAILED
    failure_reason  VARCHAR(255),
    created_at      TIMESTAMPTZ   NOT NULL
);

-- ---------------------------------------------------------------------------------------
-- OUTBOX: eventos pendientes de publicar en Kafka (se escriben en la MISMA transacción que
-- el cambio de negocio; OutboxRelay los publica y marca published_at).
-- ---------------------------------------------------------------------------------------
CREATE TABLE outbox_events (
    id            BIGSERIAL     PRIMARY KEY,
    event_id      UUID          NOT NULL UNIQUE,
    topic         VARCHAR(100)  NOT NULL,
    aggregate_id  VARCHAR(100)  NOT NULL,
    payload       TEXT          NOT NULL,
    created_at    TIMESTAMPTZ   NOT NULL,
    published_at  TIMESTAMPTZ
);
-- Índice parcial: solo indexa las filas aún no publicadas (las que busca el relay).
CREATE INDEX idx_outbox_pending ON outbox_events (id) WHERE published_at IS NULL;

-- ---------------------------------------------------------------------------------------
-- IDEMPOTENCIA: eventos de Kafka ya procesados por este servicio.
-- ---------------------------------------------------------------------------------------
CREATE TABLE processed_events (
    event_id      UUID          PRIMARY KEY,
    topic         VARCHAR(100)  NOT NULL,
    processed_at  TIMESTAMPTZ   NOT NULL
);
