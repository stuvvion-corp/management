--- This migration creates the catalog.application table, which stores information about applications within the ecosystem.
CREATE TABLE catalog.application (
    id          uuid        PRIMARY KEY,
    app_key     text        NOT NULL,
    name        text        NOT NULL,
    kind        text        NOT NULL,
    status      text        NOT NULL DEFAULT 'ACTIVE',
    created_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT application_key_format CHECK (app_key ~ '^[a-z][a-z0-9-]{1,39}$'),
    CONSTRAINT application_kind_enum  CHECK (kind IN ('CMS', 'ECOMMERCE', 'FITNESS', 'INVOICING', 'ERP', 'OTHER')),
    CONSTRAINT application_status_enum CHECK (status IN ('ACTIVE', 'RETIRED'))
);
CREATE UNIQUE INDEX application_key_uq ON catalog.application (app_key);

-- Reference data: current applications within the ecosystem.
INSERT INTO catalog.application (id, app_key, name, kind) VALUES
    ('0192f000-0000-7000-8000-000000000001', 'stuvgraph',    'StuvGraph – The Integrated Content Platform.', 'CMS'),
    ('0192f000-0000-7000-8000-000000000002', 'stuvcommerce', 'StuvCommerce – The Integrated E-commerce Platform.',       'ECOMMERCE'),
    ('0192f000-0000-7000-8000-000000000003','stuvfit', 'StuvFit – All-in-One Fitness Hub for Gyms, Coaches & Athletes.',       'FITNESS'),
    ('0192f000-0000-7000-8000-000000000004','stuvfact', 'StuvFact – Smart e-Invoicing Solutions.',       'INVOICING'),
    ('0192f000-0000-7000-8000-000000000005','stuverp', 'StuvERP – The Integrated Business Platform.',       'ERP');