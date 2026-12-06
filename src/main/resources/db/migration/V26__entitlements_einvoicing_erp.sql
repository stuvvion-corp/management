-- Catálogo de entitlements de las apps INDEPENDIENTES StuvFact (app_key `stuvfact`) y StuvERP (app_key `stuverp`).
-- Solo AÑADE definiciones (los planes se crean con el flujo normal de planes de Management; ver docs/EINVOICING_ERP_PLANS.md). Idempotente.
-- Política de fallo: módulos y límites FAIL_CLOSED (comprobantes y contabilidad no se emiten sin saber si el plan lo permite);
-- la cuota mensual de documentos es FAIL_OPEN para no detener la emisión por una caída de Management (el uso se concilia después).
INSERT INTO plans.entitlement_definition (key, value_type, description, unit, failure_policy) VALUES
    -- StuvFact (facturación electrónica)
    ('module.einvoicing',                 'BOOLEAN',      'Module: electronic invoicing (StuvFact)',                    'flag',  'FAIL_CLOSED'),
    ('module.einvoicing_ec',              'BOOLEAN',      'Module: Ecuador (SRI) documents',                            'flag',  'FAIL_CLOSED'),
    ('module.einvoicing_cl',              'BOOLEAN',      'Module: Chile (SII) documents',                              'flag',  'FAIL_CLOSED'),
    ('module.einvoicing_void',            'BOOLEAN',      'Module: voiding workflow (request + receiver confirmation)', 'flag',  'FAIL_CLOSED'),
    ('einvoicing.documents.monthly',      'QUOTA_PERIOD', 'Tax documents issued per billing period',                    'documents/period', 'FAIL_OPEN'),
    ('einvoicing.issuers.max',            'INT_LIMIT',    'Maximum number of issuers (RUC/RUT) per organization',       'count', 'FAIL_CLOSED'),
    ('einvoicing.emission_points.max',    'INT_LIMIT',    'Maximum number of emission points',                          'count', 'FAIL_CLOSED'),
    -- StuvERP
    ('module.erp',                        'BOOLEAN',      'Module: ERP (StuvERP)',                                      'flag',  'FAIL_CLOSED'),
    ('module.erp_accounting',             'BOOLEAN',      'Module: general ledger, periods and financial statements',   'flag',  'FAIL_CLOSED'),
    ('module.erp_inventory',              'BOOLEAN',      'Module: inventory, kardex and valuation',                    'flag',  'FAIL_CLOSED'),
    ('module.erp_purchasing',             'BOOLEAN',      'Module: purchasing and payables',                            'flag',  'FAIL_CLOSED'),
    ('module.erp_sales',                  'BOOLEAN',      'Module: sales and receivables',                              'flag',  'FAIL_CLOSED'),
    ('erp.companies.max',                 'INT_LIMIT',    'Maximum number of legal entities (companies)',               'count', 'FAIL_CLOSED'),
    ('erp.branches.max',                  'INT_LIMIT',    'Maximum number of branches/warehouses',                      'count', 'FAIL_CLOSED'),
    ('erp.users.max',                     'INT_LIMIT',    'Maximum number of ERP users',                                'count', 'FAIL_CLOSED')
    ON CONFLICT (key) DO NOTHING;
