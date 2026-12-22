-- Registro de peticiones para el equipo de plataforma. Solo metadatos: sin cuerpos, sin IP, sin persona y sin la ruta real, que lleva ids.
CREATE SCHEMA observability;

CREATE TABLE observability.request_log (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    request_id      uuid         NOT NULL,
    caller          text         NOT NULL,
    client          varchar(80),                        -- app o cuenta de servicio; NULL para personas
    organization_id uuid,
    method          varchar(8)   NOT NULL,
    route           varchar(200) NOT NULL,              -- patrón: /api/v1/organizations/{id}
    status          smallint     NOT NULL,
    duration_ms     integer      NOT NULL,
    error           varchar(80),                        -- tipo de la excepción, nunca su mensaje
    created_at      timestamptz  NOT NULL,
    CONSTRAINT request_log_caller CHECK (caller IN ('ADMIN', 'CUSTOMER', 'SERVICE', 'ANONYMOUS'))
);
CREATE INDEX request_log_time_idx ON observability.request_log (created_at);
