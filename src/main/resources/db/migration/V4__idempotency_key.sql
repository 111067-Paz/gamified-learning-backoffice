-- US-01 T12: Idempotency-Key para el endpoint PUT de parametros.
-- Guarda la respuesta ya generada para que un reenvio de la misma clave
-- (mismo header Idempotency-Key) devuelva el resultado anterior sin crear
-- otra version del parametro. TTL de 24hs: pasado ese tiempo la clave
-- se considera vencida y se permite volver a usarla (se sobreescribe).

CREATE SCHEMA IF NOT EXISTS administration;

CREATE TABLE IF NOT EXISTS administration.idempotency_key (
    id             VARCHAR(200) PRIMARY KEY,
    param_key      VARCHAR(50)   NOT NULL,
    response_body  TEXT          NOT NULL,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_idempotency_key_created_at
    ON administration.idempotency_key (created_at);
