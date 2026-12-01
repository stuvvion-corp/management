-- (1) Las líneas de factura pueden ser cargos recurrentes de integraciones.
ALTER TABLE billing.invoice_line DROP CONSTRAINT invoice_line_kind;
ALTER TABLE billing.invoice_line ADD CONSTRAINT invoice_line_kind CHECK (kind IN ('RECURRING', 'OVERAGE', 'INTEGRATION'));

-- (2) Eventos de ciclo de vida de integraciones: las aplicaciones los consumen (pull, por cursor) para activar/limpiar
--     (revocar tokens, webhooks, tareas) sin depender de un webhook entrante. Solo-inserción (también por permisos).
CREATE TABLE integrations.install_event (
    id               uuid        PRIMARY KEY,
    install_id       uuid        NOT NULL REFERENCES integrations.integration_install (id),
    organization_id  uuid        NOT NULL,
    app_key          text        NOT NULL,
    integration_key  text        NOT NULL,
    type             text        NOT NULL,
    created_at       timestamptz NOT NULL,
    CONSTRAINT install_event_type CHECK (type IN ('ACTIVATED','DISABLED','REJECTED'))
);
CREATE INDEX install_event_app_idx ON integrations.install_event (app_key, created_at, id);
