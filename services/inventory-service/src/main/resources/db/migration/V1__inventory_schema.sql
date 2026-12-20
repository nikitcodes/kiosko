-- Esquema de inventory_db
CREATE TABLE stock_items (
    sku         VARCHAR(40)  PRIMARY KEY,
    available   INTEGER      NOT NULL CHECK (available >= 0),   -- se puede vender
    reserved    INTEGER      NOT NULL CHECK (reserved >= 0),    -- apartado por pedidos en curso
    updated_at  TIMESTAMPTZ  NOT NULL
);

CREATE TABLE reservations (
    id          UUID         PRIMARY KEY,
    order_id    UUID         NOT NULL,
    sku         VARCHAR(40)  NOT NULL REFERENCES stock_items (sku),
    quantity    INTEGER      NOT NULL CHECK (quantity > 0),
    status      VARCHAR(20)  NOT NULL,                          -- RESERVED | COMMITTED | RELEASED
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    UNIQUE (order_id, sku)
);
CREATE INDEX idx_reservations_order ON reservations (order_id);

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
