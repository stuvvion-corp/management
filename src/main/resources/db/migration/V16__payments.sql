-- Cobros en línea (Stripe / Nuvei). Un cobro = una página de pago alojada por el proveedor.
-- NUNCA se guardan datos de tarjeta ni secretos; solo ids del proveedor y la URL de pago.
CREATE SCHEMA payments;

CREATE TABLE payments.payment (
    id                  uuid        PRIMARY KEY,
    provider            text        NOT NULL,
    purpose             text        NOT NULL,
    reference_id        uuid        NOT NULL,              -- instalación de integración o factura
    organization_id     uuid        NOT NULL,
    amount_minor        bigint      NOT NULL,
    currency            text        NOT NULL,
    description         text        NOT NULL,
    status              text        NOT NULL,
    provider_session_id text,
    provider_reference  text,
    checkout_url        text,
    created_at          timestamptz NOT NULL,
    updated_at          timestamptz NOT NULL,
    settled_at          timestamptz,
    notified_at         timestamptz,                       -- cuándo se avisó al contexto dueño de la referencia
    version             bigint      NOT NULL DEFAULT 0,
    CONSTRAINT payment_provider CHECK (provider IN ('STRIPE','NUVEI')),
    CONSTRAINT payment_purpose  CHECK (purpose IN ('INTEGRATION_INSTALL','INVOICE')),
    CONSTRAINT payment_status   CHECK (status IN ('PENDING','SUCCEEDED','EXPIRED','CANCELLED')),
    CONSTRAINT payment_amount   CHECK (amount_minor > 0),
    CONSTRAINT payment_currency CHECK (currency ~ '^[A-Z]{3}$')
);

-- Un solo cobro abierto por referencia (idempotencia) y un solo cobro exitoso por referencia (sin doble pago).
CREATE UNIQUE INDEX payment_one_open_per_reference ON payments.payment (purpose, reference_id) WHERE status = 'PENDING';
CREATE UNIQUE INDEX payment_one_success_per_reference ON payments.payment (purpose, reference_id) WHERE status = 'SUCCEEDED';
CREATE UNIQUE INDEX payment_provider_session ON payments.payment (provider, provider_session_id) WHERE provider_session_id IS NOT NULL;
CREATE INDEX payment_unnotified ON payments.payment (settled_at) WHERE notified_at IS NULL AND status <> 'PENDING';
CREATE INDEX payment_organization ON payments.payment (organization_id, created_at DESC);

-- La instalación de integración conserva el enlace de pago mientras espera el pago.
ALTER TABLE integrations.integration_install ADD COLUMN checkout_url text;
