-- Esquema de catalog_db. Dinero en NUMERIC(12,2): nunca uses FLOAT/DOUBLE para dinero
-- (0.1 + 0.2 = 0.30000000000000004 en coma flotante).
CREATE TABLE products (
    id           UUID          PRIMARY KEY,
    sku          VARCHAR(40)   NOT NULL UNIQUE,   -- código de negocio; los otros servicios usan el SKU
    name         VARCHAR(150)  NOT NULL,
    description  VARCHAR(1000) NOT NULL,
    price        NUMERIC(12,2) NOT NULL CHECK (price > 0),
    currency     VARCHAR(3)    NOT NULL,
    active       BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMPTZ   NOT NULL,
    updated_at   TIMESTAMPTZ   NOT NULL
);
