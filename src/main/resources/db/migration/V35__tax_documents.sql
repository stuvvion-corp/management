-- Datos fiscales del cliente (a quién se emite la factura electrónica) y factura electrónica de cada cobro (la emite einvoicing).
CREATE TABLE billing.customer_profile (
    organization_id uuid         PRIMARY KEY,
    id_type         text         NOT NULL,
    id_number       varchar(20)  NOT NULL,
    legal_name      varchar(300) NOT NULL,
    address         varchar(300) NOT NULL,
    email           varchar(250) NOT NULL,
    updated_by      text         NOT NULL,
    updated_at      timestamptz  NOT NULL,
    CONSTRAINT customer_profile_id_type CHECK (id_type IN ('RUC', 'CEDULA', 'PASSPORT', 'FOREIGN_ID'))
);

-- Una fila por factura cobrada. Los datos enviados quedan fijos desde el primer intento: así un reintento repite la misma solicitud.
CREATE TABLE billing.tax_document (
    invoice_id           uuid         PRIMARY KEY REFERENCES billing.invoice (id),
    organization_id      uuid         NOT NULL,
    status               text         NOT NULL,
    payment_method       varchar(2)   NOT NULL,               -- forma de pago del SRI: 19 tarjeta de crédito, 20 otros con sistema financiero
    request_no           integer      NOT NULL DEFAULT 1,     -- cambia al reintentar un rechazo: es otra solicitud para einvoicing
    issue_date           date,
    buyer_id_type        text,
    buyer_id_number      varchar(20),
    buyer_name           varchar(300),
    buyer_address        varchar(300),
    buyer_email          varchar(250),
    external_id          uuid,                                -- id del comprobante en einvoicing
    access_key           varchar(49),
    authorization_number varchar(49),
    authorized_at        timestamptz,
    attempts             integer      NOT NULL DEFAULT 0,
    next_attempt_at      timestamptz  NOT NULL,
    last_error           varchar(500),
    created_at           timestamptz  NOT NULL,
    updated_at           timestamptz  NOT NULL,
    version              bigint       NOT NULL DEFAULT 0,
    CONSTRAINT tax_document_status CHECK (status IN ('PENDING', 'SENT', 'AUTHORIZED', 'REJECTED', 'CANCELLED', 'VOID_REQUIRED', 'VOIDED'))
);
CREATE INDEX tax_document_due_idx ON billing.tax_document (next_attempt_at) WHERE status IN ('PENDING', 'SENT');
CREATE INDEX tax_document_status_idx ON billing.tax_document (status, created_at DESC);
CREATE INDEX tax_document_org_idx ON billing.tax_document (organization_id, created_at DESC);
