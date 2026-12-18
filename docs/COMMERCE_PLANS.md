# Planes de StuvCommerce (nivel "tienda tipo Shopify, con más beneficios")

Fuente de verdad: `ops/seed/dev-seed.sql` (planes iniciales) + catálogo `plans.entitlement_definition` (V23, **V24**). Los precios son valores iniciales EDITABLES por un admin
(nueva versión + aprobación de 4 ojos). Anual = 10 mensualidades. Enterprise = "contactar ventas" (no se siembra). No se compararon precios actuales de terceros: la matriz toma
las **categorías de funciones** habituales de plataformas tipo Shopify y las mejora donde se indica.

| Capacidad | Starter (14 USD/mes) | Professional (30) | Business (80) |
|---|---|---|---|
| Productos (`ecommerce.products.max`) | 1.000 | 10.000 | 100.000 |
| Pedidos / periodo (`ecommerce.orders.monthly`) | 500 | 5.000 | 50.000 |
| Cuentas de staff | 3 | 10 | 30 |
| Ubicaciones de inventario | 1 | 3 | 10 |
| Claves de tienda (API pública) | 2 | 10 | 50 |
| Monedas de venta | 1 | 5 | 20 |
| Dominios propios | 1 | 3 | 10 |
| Códigos de descuento activos | 25 | 500 | ilimitado |
| **Comisión de plataforma por transacción** | **0 %** | **0 %** | **0 %** |
| Peticiones API / periodo · RPS | 250 k · 10 | 1 M · 25 | 5 M · 60 |
| Almacenamiento · subida máx. | 10 GB · 50 MB | 50 GB · 100 MB | 250 GB · 250 MB |
| SLA de primera respuesta (h) | 48 | 24 | 4 |
| **Contenido/páginas de la tienda con StuvGraph** (`module.cms_storefront`) | ✔ | ✔ | ✔ |
| Importación/exportación masiva · webhooks · descuentos | ✔ | ✔ | ✔ |
| Recuperación de carritos abandonados · tarjetas regalo · multimoneda · informes avanzados · análisis de fraude | — | ✔ | ✔ |
| Precios B2B/mayorista · personalización del checkout · soporte prioritario | — | — | ✔ |

**Dónde aportamos más:** comisión de plataforma 0 % en todos los planes, descuentos/webhooks/importación desde el plan base, contenido de la tienda con el CMS incluido, claves de tienda
y API incluidas desde el inicio, y SLA de soporte explícito por plan.

## Qué se aplica HOY y qué es solo definición comercial

| Entitlement | ¿Lo aplica StuvCommerce hoy? |
|---|---|
| `ecommerce.products.max` | **Sí** (alta de producto) |
| `ecommerce.orders.monthly` | **Sí** (inicio de checkout; cuenta pedidos no cancelados del mes) |
| `ecommerce.stores.max` | **Sí** (alta de tienda, stuvcommerce ≥ 1.1.0). Si el plan no lo fija, Commerce asume 1 tienda: fíjalo en cada plan de Commerce |
| Estado de suscripción `TRIAL`/`ACTIVE` | **Sí** (todas las operaciones de escritura y el checkout) |
| `ecommerce.storefront_keys.max`, `staff`, `locations`, `currencies`, `custom_domains`, `discount_codes`, `transaction_fee.bps` | **No**: definido en el plan; falta el módulo/enforcement en Commerce |
| Todos los `module.*` (descuentos, carrito abandonado, tarjetas regalo, multimoneda, informes, fraude, B2B, checkout, soporte) | **No**: las funciones aún no existen en Commerce |
| `api.requests.*` (cuota y RPS) | **No** en Commerce (solo el CMS lo aplica); el uso por pedido sí se reporta (`ecommerce.orders`) |

Mientras una función no exista, no debe venderse ni mostrarse como incluida en el portal. El seed siembra además una tarifa de overage para `ecommerce.orders` (INT-05: starter 30¢, professional 20¢, business 10¢ por pedido sobre la cuota `ecommerce.orders.monthly`; valores iniciales editables con nueva versión + 4 ojos). Los planes de StuvGraph **no** conceden `module.ecommerce` ni `ecommerce.*` (el CMS ya no tiene comercio).
