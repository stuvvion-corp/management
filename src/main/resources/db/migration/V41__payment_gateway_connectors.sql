-- Pasarelas que Payments sabe usar, visibles en el módulo Integraciones de Payments y StuvCommerce. Se retiran o se cambian desde Manager.
INSERT INTO integrations.integration (id, integration_key, name, description, app_keys, pricing_model, currency, status, created_at, updated_at)
SELECT ('0192f000-0000-7000-8000-0000000041' || n)::uuid, key, name, description, ARRAY['stuvpayments', 'stuvcommerce'], 'FREE', 'USD', 'ACTIVE', now(), now()
FROM (VALUES
    ('01', 'pasarela-nuvei', 'Nuvei', 'Tarjetas en Ecuador con la afiliación del cliente a Nuvei.'),
    ('02', 'pasarela-placetopay', 'PlacetoPay', 'Checkout de PlacetoPay (Evertec).'),
    ('03', 'pasarela-paypal', 'PayPal', 'Pagos con PayPal.'),
    ('04', 'pasarela-stripe', 'Stripe', 'Stripe Checkout, para cuentas en países que Stripe admite.')
) AS c (n, key, name, description)
ON CONFLICT (integration_key) DO NOTHING;
