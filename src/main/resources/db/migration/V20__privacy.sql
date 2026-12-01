-- Privacidad / LOPDP: RoPA (inventario de tratamientos), solicitudes de titulares y registro de vulneraciones.
-- No almacena datos personales de clientes; el único dato personal es el contacto del titular que solicita (para poder responderle).
CREATE SCHEMA privacy;

CREATE TABLE privacy.processing_activity (
    id                      uuid        PRIMARY KEY,
    name                    text        NOT NULL,
    purpose                 text        NOT NULL,
    legal_basis             text        NOT NULL,
    data_categories         text[]      NOT NULL,
    data_subjects           text[]      NOT NULL,
    recipients              text[]      NOT NULL DEFAULT '{}',
    processors              text[]      NOT NULL DEFAULT '{}',
    retention_period        text        NOT NULL,
    international_transfers text,
    security_measures       text[]      NOT NULL DEFAULT '{}',
    owner                   text        NOT NULL,
    active                  boolean     NOT NULL DEFAULT true,
    created_at              timestamptz NOT NULL,
    updated_at              timestamptz NOT NULL,
    CONSTRAINT pa_basis CHECK (legal_basis IN ('CONSENT','CONTRACT','LEGAL_OBLIGATION','VITAL_INTERESTS','PUBLIC_INTEREST','LEGITIMATE_INTEREST'))
);
CREATE UNIQUE INDEX pa_name_uq ON privacy.processing_activity (lower(name));

CREATE TABLE privacy.subject_request (
    id              uuid        PRIMARY KEY,
    type            text        NOT NULL,
    status          text        NOT NULL,
    subject_contact text        NOT NULL,
    organization_id uuid,
    description     text        NOT NULL,
    received_at     timestamptz NOT NULL,
    due_at          timestamptz NOT NULL,
    completed_at    timestamptz,
    resolution      text,
    handled_by      text,
    updated_at      timestamptz NOT NULL,
    CONSTRAINT sr_type CHECK (type IN ('ACCESS','RECTIFICATION','ERASURE','OBJECTION','PORTABILITY','RESTRICTION','AUTOMATED_DECISION')),
    CONSTRAINT sr_status CHECK (status IN ('RECEIVED','IN_PROGRESS','COMPLETED','REJECTED'))
);
CREATE INDEX sr_list_idx ON privacy.subject_request (received_at DESC, id DESC);
CREATE INDEX sr_open_idx ON privacy.subject_request (due_at) WHERE status IN ('RECEIVED','IN_PROGRESS');

CREATE TABLE privacy.breach (
    id                            uuid        PRIMARY KEY,
    title                         text        NOT NULL,
    description                   text        NOT NULL,
    severity                      text        NOT NULL,
    status                        text        NOT NULL,
    detected_at                   timestamptz NOT NULL,
    data_categories               text[]      NOT NULL DEFAULT '{}',
    affected_subjects_estimate    integer,
    authority_notification_due_at timestamptz NOT NULL,
    authority_notified_at         timestamptz,
    subjects_notified_at          timestamptz,
    containment                   text,
    root_cause                    text,
    reported_by                   text        NOT NULL,
    updated_at                    timestamptz NOT NULL,
    CONSTRAINT br_sev CHECK (severity IN ('LOW','MEDIUM','HIGH','CRITICAL')),
    CONSTRAINT br_status CHECK (status IN ('DETECTED','CONTAINED','NOTIFIED','CLOSED'))
);
CREATE INDEX breach_list_idx ON privacy.breach (detected_at DESC, id DESC);
