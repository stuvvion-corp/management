-- STUVVION Payments como aplicación con planes propios (app_key `stuvpayments`): su IA lee `ai.tokens.monthly` del plan.
INSERT INTO catalog.application (id, app_key, name, kind) VALUES
    ('0192f000-0000-7000-8000-000000000006', 'stuvpayments', 'STUVVION Payments – Collections and payments.', 'OTHER')
    ON CONFLICT (app_key) DO NOTHING;
-- Medida de consumo de IA. Sin ella, los eventos `ai.tokens` de StuvGraph y Payments se rechazan con UNKNOWN_METRIC.
INSERT INTO metering.metric (key, unit, entitlement_key, description) VALUES
    ('ai.tokens', 'tokens', 'ai.tokens.monthly', 'AI tokens consumed')
    ON CONFLICT (key) DO NOTHING;
UPDATE plans.entitlement_definition SET description = 'Monthly AI tokens included in the plan' WHERE key = 'ai.tokens.monthly';
