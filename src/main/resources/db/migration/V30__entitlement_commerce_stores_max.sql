-- Límite de tiendas por organización en StuvCommerce (multi-store, stuvcommerce v1.1.0). Commerce lee `ecommerce.stores.max`;
-- si el plan no lo publica asume 1 tienda (fail-closed), así que cada plan debe fijarlo explícitamente.
-- Solo AÑADE la definición; los valores por plan se editan con el flujo normal de planes. Idempotente.
INSERT INTO plans.entitlement_definition (key, value_type, description, unit, failure_policy) VALUES
    ('ecommerce.stores.max', 'INT_LIMIT', 'Maximum number of stores per organization', 'count', 'FAIL_CLOSED')
ON CONFLICT (key) DO NOTHING;
