-- Cuota mensual de tokens de IA de StuvGraph (la API la lee como `ai.tokens.monthly`). Sin esta definición no se puede fijar en un plan.
INSERT INTO plans.entitlement_definition (key, value_type, description, unit, failure_policy) VALUES
    ('ai.tokens.monthly', 'INT_LIMIT', 'Monthly AI tokens included (StuvGraph); above it, credits or next-invoice billing apply', 'tokens', 'FAIL_CLOSED')
ON CONFLICT (key) DO NOTHING;
