-- Esquema de notification_db: historial de correos enviados
CREATE TABLE notifications (
    id          UUID          PRIMARY KEY,
    order_id    UUID          NOT NULL,
    recipient   VARCHAR(254)  NOT NULL,
    type        VARCHAR(30)   NOT NULL,      -- ORDER_CONFIRMED | ORDER_CANCELLED
    subject     VARCHAR(200)  NOT NULL,
    body        TEXT          NOT NULL,
    sent_at     TIMESTAMPTZ   NOT NULL
);
CREATE INDEX idx_notifications_recipient ON notifications (recipient, sent_at DESC);

-- IDEMPOTENCIA: eventos de Kafka ya procesados por este servicio.
CREATE TABLE processed_events (
    event_id      UUID          PRIMARY KEY,
    topic         VARCHAR(100)  NOT NULL,
    processed_at  TIMESTAMPTZ   NOT NULL
);
