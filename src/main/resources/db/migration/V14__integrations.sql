-- Catálogo de integraciones (autoritativo en Management) e instalaciones por organización/aplicación.
-- NUNCA se guardan secretos: solo `config_ref`, una referencia opaca al secreto en el almacén de la aplicación que usa la integración.
-- Importes en unidades menores (bigint) + moneda ISO 4217.
CREATE SCHEMA integrations;

CREATE TABLE integrations.integration (
    id                  uuid        PRIMARY KEY,
    integration_key     text        NOT NULL,
    name                text        NOT NULL,
    description         text,
    app_keys            text[]      NOT NULL,              -- aplicaciones donde es instalable (compatibilidad)
    pricing_model       text        NOT NULL,
    currency            text        NOT NULL,
    activation_fee_minor bigint     NOT NULL DEFAULT 0,
    recurring_fee_minor  bigint     NOT NULL DEFAULT 0,
    usage_unit          text,
    usage_price_minor   bigint      NOT NULL DEFAULT 0,
    included_units      bigint      NOT NULL DEFAULT 0,
    entitlement_key     text,                              -- si existe, la organización debe tener ese entitlement >= 1
    status              text        NOT NULL,
    created_at          timestamptz NOT NULL,
    updated_at          timestamptz NOT NULL,
    version             bigint      NOT NULL DEFAULT 0,
    CONSTRAINT integration_key_format CHECK (integration_key ~ '^[a-z][a-z0-9-]{2,59}$'),
    CONSTRAINT integration_pricing CHECK (pricing_model IN ('FREE','ONE_TIME','RECURRING','USAGE')),
    CONSTRAINT integration_status CHECK (status IN ('ACTIVE','RETIRED')),
    CONSTRAINT integration_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT integration_amounts CHECK (activation_fee_minor >= 0 AND recurring_fee_minor >= 0 AND usage_price_minor >= 0 AND included_units >= 0),
    CONSTRAINT integration_apps CHECK (cardinality(app_keys) >= 1)
);
CREATE UNIQUE INDEX integration_key_uq ON integrations.integration (integration_key);
CREATE INDEX integration_apps_idx ON integrations.integration USING gin (app_keys);

CREATE TABLE integrations.integration_install (
    id               uuid        PRIMARY KEY,
    integration_id   uuid        NOT NULL REFERENCES integrations.integration (id),
    organization_id  uuid        NOT NULL,
    app_key          text        NOT NULL,
    status           text        NOT NULL,
    terms_snapshot   jsonb       NOT NULL,                 -- condiciones comerciales aceptadas al solicitar (inmutables)
    config_ref       text,
    payment_reference text,
    requested_by     text        NOT NULL,
    created_at       timestamptz NOT NULL,
    updated_at       timestamptz NOT NULL,
    activated_at     timestamptz,
    disabled_at      timestamptz,
    version          bigint      NOT NULL DEFAULT 0,
    CONSTRAINT install_status CHECK (status IN ('REQUESTED','PENDING_PAYMENT','ACTIVE','DISABLED','REJECTED'))
);
-- Una instalación viva (no deshabilitada ni rechazada) por (organización, aplicación, integración).
CREATE UNIQUE INDEX install_live_uq ON integrations.integration_install (organization_id, app_key, integration_id)
    WHERE status IN ('REQUESTED','PENDING_PAYMENT','ACTIVE');
CREATE INDEX install_org_idx ON integrations.integration_install (organization_id, created_at DESC, id DESC);
CREATE INDEX install_status_idx ON integrations.integration_install (status, created_at DESC, id DESC);

-- Semilla de ejemplo [VERIFICAR precios con negocio]: integración oficial CMS <-> Ecommerce (opcional, gratuita).
INSERT INTO integrations.integration (id, integration_key, name, description, app_keys, pricing_model, currency, status, created_at, updated_at)
VALUES ('0192f5a0-0000-7000-8000-000000000001', 'ecommerce-link', 'STUVVION Ecommerce Integration',
        'Conecta StuvGraph con una instancia de StuvCommerce mediante APIs y webhooks.', ARRAY['stuvgraph'], 'FREE', 'USD', 'ACTIVE', now(), now());
