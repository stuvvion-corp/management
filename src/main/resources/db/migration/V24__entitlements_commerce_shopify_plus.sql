-- Catálogo de entitlements de StuvCommerce a nivel "Shopify con más beneficios" (app_key `stuvcommerce`).
-- Solo AÑADE definiciones (los planes que las usan se siembran/editan con el flujo normal de planes). Idempotente.
-- Política de fallo: límites de capacidad FAIL_OPEN (no cortar ventas por una caída de Management; el uso se concilia después); módulos FAIL_CLOSED.
INSERT INTO plans.entitlement_definition (key, value_type, description, unit, failure_policy) VALUES
    ('ecommerce.orders.monthly',          'QUOTA_PERIOD', 'Orders per billing period',                              'orders/period', 'FAIL_OPEN'),
    ('ecommerce.staff.max',               'INT_LIMIT',    'Maximum number of staff accounts in the store',          'count', 'FAIL_CLOSED'),
    ('ecommerce.locations.max',           'INT_LIMIT',    'Maximum number of inventory locations',                  'count', 'FAIL_CLOSED'),
    ('ecommerce.storefront_keys.max',     'INT_LIMIT',    'Maximum number of storefront (public API) keys',         'count', 'FAIL_CLOSED'),
    ('ecommerce.currencies.max',          'INT_LIMIT',    'Maximum number of selling currencies',                   'count', 'FAIL_CLOSED'),
    ('ecommerce.custom_domains.max',      'INT_LIMIT',    'Maximum number of custom domains for the storefront',    'count', 'FAIL_CLOSED'),
    ('ecommerce.discount_codes.max',      'INT_LIMIT',    'Maximum number of active discount codes',                'count', 'FAIL_CLOSED'),
    ('ecommerce.transaction_fee.bps',     'INT_LIMIT',    'Platform fee per transaction in basis points (0 = none)', 'bps',  'FAIL_CLOSED'),
    ('support.sla_hours',                 'INT_LIMIT',    'First-response support SLA in hours',                    'hours', 'FAIL_CLOSED'),
    ('module.cms_storefront',             'BOOLEAN',      'Module: storefront pages/content powered by StuvGraph',  'flag', 'FAIL_CLOSED'),
    ('module.bulk_import_export',         'BOOLEAN',      'Module: bulk import/export of catalog and orders',       'flag', 'FAIL_CLOSED'),
    ('module.webhooks',                   'BOOLEAN',      'Module: outbound webhooks',                              'flag', 'FAIL_CLOSED'),
    ('module.discount_codes',             'BOOLEAN',      'Module: discount codes and automatic discounts',        'flag', 'FAIL_CLOSED'),
    ('module.abandoned_cart',             'BOOLEAN',      'Module: abandoned-cart recovery',                        'flag', 'FAIL_CLOSED'),
    ('module.gift_cards',                 'BOOLEAN',      'Module: gift cards',                                     'flag', 'FAIL_CLOSED'),
    ('module.multicurrency',              'BOOLEAN',      'Module: multi-currency pricing and checkout',            'flag', 'FAIL_CLOSED'),
    ('module.advanced_reports',           'BOOLEAN',      'Module: advanced sales and inventory reports',           'flag', 'FAIL_CLOSED'),
    ('module.fraud_analysis',             'BOOLEAN',      'Module: order fraud analysis',                           'flag', 'FAIL_CLOSED'),
    ('module.b2b_pricing',                'BOOLEAN',      'Module: B2B price lists and wholesale',                  'flag', 'FAIL_CLOSED'),
    ('module.checkout_customization',     'BOOLEAN',      'Module: checkout customization',                         'flag', 'FAIL_CLOSED'),
    ('module.priority_support',           'BOOLEAN',      'Module: priority support channel',                       'flag', 'FAIL_CLOSED')
    ON CONFLICT (key) DO NOTHING;
