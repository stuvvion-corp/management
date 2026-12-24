-- 3DS: autenticación que el titular tiene a medias en el navegador. Sin ella el proveedor no puede aprobar el intento, así que uno abandonado
-- no bloquea el siguiente (a diferencia de un intento en revisión).
ALTER TABLE payments.payment
    ADD COLUMN card_authentication text,
    ADD CONSTRAINT payment_card_authentication CHECK (card_authentication IS NULL OR card_authentication IN ('METHOD', 'CHALLENGE'));

-- Renovación de una suscripción: el período siguiente empieza donde terminó el anterior.
ALTER TABLE entitlements.subscription_event DROP CONSTRAINT subscription_event_type_enum;
ALTER TABLE entitlements.subscription_event ADD CONSTRAINT subscription_event_type_enum
    CHECK (event_type IN ('ASSIGNED', 'PLAN_CHANGED', 'PLAN_CHANGE_SCHEDULED', 'CANCEL_SCHEDULED', 'CANCELED', 'SUSPENDED', 'REACTIVATED', 'RENEWED'));

-- Renovación automática aceptada por el cliente. Una por suscripción. Nunca guarda el número de tarjeta: solo el token de Nuvei, cifrado, y
-- los datos para reconocerla. El importe y el período son lo que el cliente aceptó: nunca se cobra más que eso sin una nueva aceptación.
CREATE TABLE billing.auto_renewal (
    id                 uuid        PRIMARY KEY,
    organization_id    uuid        NOT NULL,
    app_key            text        NOT NULL,
    subscription_id    uuid        NOT NULL UNIQUE,
    status             text        NOT NULL,
    invoice_id         uuid        NOT NULL REFERENCES billing.invoice (id), -- factura con la que se autenticó la tarjeta
    amount_minor       bigint      NOT NULL,
    currency           text        NOT NULL,
    period             text        NOT NULL,
    terms_version      text        NOT NULL,
    accepted_at        timestamptz NOT NULL,
    accepted_by        text        NOT NULL,
    accepted_ip        text,
    payer_email        text        NOT NULL,
    card_token_cipher  text,                                                 -- NULL al cancelar
    card_token_key_id  text,
    card_brand         text,
    card_last4         text,
    card_expiry        text,
    due_at             timestamptz,
    next_attempt_at    timestamptz,
    attempts           integer     NOT NULL DEFAULT 0,
    notice_sent_for    timestamptz,                                          -- vencimiento del que ya se avisó
    reason             text,
    created_at         timestamptz NOT NULL,
    updated_at         timestamptz NOT NULL,
    version            bigint      NOT NULL DEFAULT 0,
    CONSTRAINT auto_renewal_status CHECK (status IN ('PENDING', 'ACTIVE', 'FAILED', 'CANCELLED')),
    CONSTRAINT auto_renewal_amount CHECK (amount_minor > 0),
    CONSTRAINT auto_renewal_last4  CHECK (card_last4 IS NULL OR card_last4 ~ '^[0-9]{4}$'),
    CONSTRAINT auto_renewal_active CHECK (status <> 'ACTIVE' OR (card_token_cipher IS NOT NULL AND due_at IS NOT NULL AND next_attempt_at IS NOT NULL))
);
CREATE INDEX auto_renewal_due_idx    ON billing.auto_renewal (next_attempt_at) WHERE status = 'ACTIVE';
CREATE INDEX auto_renewal_notice_idx ON billing.auto_renewal (due_at) WHERE status = 'ACTIVE';
