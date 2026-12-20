-- =====================================================================================
-- ESQUEMA DE auth_db  (lo ejecuta Flyway automáticamente al arrancar auth-service)
-- =====================================================================================
-- Flyway lleva un historial en la tabla "flyway_schema_history". Cada archivo V<n>__desc.sql
-- se ejecuta UNA sola vez y en orden. Nunca edites un script ya aplicado: crea uno nuevo (V2__...).
--
-- Regla de oro de seguridad en esta base: NUNCA guardamos secretos en texto plano.
--   * contraseñas      -> hash BCrypt (lento a propósito, con "sal")
--   * refresh tokens, tokens de correo, retos MFA, códigos de recuperación -> hash SHA-256
--   * secreto TOTP     -> cifrado con AES-256-GCM (hay que poder descifrarlo para validar códigos)
-- =====================================================================================

CREATE TABLE users (
    id                     UUID         PRIMARY KEY,
    email                  VARCHAR(254) NOT NULL UNIQUE,      -- siempre en minúsculas
    password_hash          VARCHAR(255) NOT NULL,             -- ej: {bcrypt}$2a$12$....
    full_name              VARCHAR(120) NOT NULL,
    role                   VARCHAR(20)  NOT NULL,             -- CUSTOMER | ADMIN
    enabled                BOOLEAN      NOT NULL DEFAULT TRUE,
    email_verified         BOOLEAN      NOT NULL DEFAULT FALSE,
    failed_login_attempts  INTEGER      NOT NULL DEFAULT 0,   -- para el bloqueo por intentos
    locked_until           TIMESTAMPTZ,                       -- NULL = no bloqueado
    totp_secret_encrypted  VARCHAR(255),                      -- NULL = 2FA nunca configurado
    totp_enabled           BOOLEAN      NOT NULL DEFAULT FALSE,
    totp_last_used_step    BIGINT,                            -- evita reusar el mismo código 2 veces
    password_changed_at    TIMESTAMPTZ  NOT NULL,
    created_at             TIMESTAMPTZ  NOT NULL,
    updated_at             TIMESTAMPTZ  NOT NULL
);

-- Un refresh token por sesión activa. Los que comparten family_id vienen del MISMO login
-- (cada refresh crea uno nuevo en la familia y revoca el anterior: "rotación").
CREATE TABLE refresh_tokens (
    id           UUID         PRIMARY KEY,
    user_id      UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    family_id    UUID         NOT NULL,
    token_hash   VARCHAR(64)  NOT NULL UNIQUE,                -- SHA-256 en hexadecimal
    expires_at   TIMESTAMPTZ  NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL,
    revoked_at   TIMESTAMPTZ,
    replaced_by  UUID,                                        -- id del token que lo reemplazó
    auth_methods VARCHAR(40)  NOT NULL,                       -- "pwd" o "pwd,otp": cómo fue el login original
    user_agent   VARCHAR(255),
    ip_address   VARCHAR(64)
);
CREATE INDEX idx_refresh_tokens_user   ON refresh_tokens (user_id);
CREATE INDEX idx_refresh_tokens_family ON refresh_tokens (family_id);

-- Tokens de un solo uso que se mandan por correo (verificar email, recuperar contraseña)
CREATE TABLE one_time_tokens (
    id          UUID         PRIMARY KEY,
    user_id     UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    purpose     VARCHAR(30)  NOT NULL,                        -- EMAIL_VERIFICATION | PASSWORD_RESET
    token_hash  VARCHAR(64)  NOT NULL UNIQUE,
    expires_at  TIMESTAMPTZ  NOT NULL,
    used_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_one_time_tokens_user ON one_time_tokens (user_id, purpose);

-- Reto de segundo factor: se crea cuando la contraseña es correcta pero falta el código 2FA
CREATE TABLE mfa_challenges (
    id          UUID         PRIMARY KEY,
    user_id     UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash  VARCHAR(64)  NOT NULL UNIQUE,
    attempts    INTEGER      NOT NULL DEFAULT 0,
    expires_at  TIMESTAMPTZ  NOT NULL,
    used_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ  NOT NULL
);

-- Códigos de recuperación: sirven UNA vez cada uno si pierdes el celular con la app 2FA
CREATE TABLE recovery_codes (
    id          UUID         PRIMARY KEY,
    user_id     UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    code_hash   VARCHAR(64)  NOT NULL,
    used_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_recovery_codes_user ON recovery_codes (user_id);
