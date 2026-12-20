-- Esquema de order_db
CREATE TABLE orders (
    id              UUID          PRIMARY KEY,
    user_id         UUID          NOT NULL,          -- claim "sub" del JWT (no hay FK: el usuario vive en OTRA base)
    user_email      VARCHAR(254)  NOT NULL,
    status          VARCHAR(20)   NOT NULL,          -- PENDING | STOCK_RESERVED | CONFIRMED | CANCELLED
    total           NUMERIC(12,2) NOT NULL,
    currency        VARCHAR(3)    NOT NULL,
    failure_reason  VARCHAR(255),
    version         BIGINT        NOT NULL,          -- bloqueo optimista (@Version)
    created_at      TIMESTAMPTZ   NOT NULL,
    updated_at      TIMESTAMPTZ   NOT NULL
);
CREATE INDEX idx_orders_user ON orders (user_id, created_at DESC);

CREATE TABLE order_items (
    id            UUID          PRIMARY KEY,
    order_id      UUID          NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    sku           VARCHAR(40)   NOT NULL,
    product_name  VARCHAR(150)  NOT NULL,            -- copia del nombre AL MOMENTO de comprar
    unit_price    NUMERIC(12,2) NOT NULL,            -- copia del precio AL MOMENTO de comprar
    quantity      INTEGER       NOT NULL CHECK (quantity > 0)
);
CREATE INDEX idx_order_items_order ON order_items (order_id);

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
