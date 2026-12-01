> **Nota 2026-11-26 (ADR-006):** ya no existe Keycloak ni ningún otro proveedor de identidad externo; lo que este documento diga sobre él es histórico. Las cuentas de servicio las emite Management (`SERVICE_ACCOUNTS.md`).

# Cobros en línea: Stripe y Nuvei

Estado: **código nuevo, sin compilar ni probado contra Stripe/Nuvei reales.** Los puntos `[VERIFICAR]` deben validarse en sandbox antes de producción. Por defecto todo está **desactivado** (`PAYMENTS_ENABLED=false`) y el sistema se comporta como antes (confirmación manual).

## Cómo funciona
Ambos proveedores usan **página de pago alojada**: el cliente paga en Stripe/Nuvei, nunca en STUVVION (no se tocan ni guardan datos de tarjeta). El resultado llega **por webhook**, que es lo único que activa o marca como pagado; la redirección del navegador solo es cosmética.

```
App (token del tenant) → POST /api/v1/integrations/{key}/installs   → 201 {status: PENDING_PAYMENT, checkoutUrl}
Tenant                 → POST /api/v1/organizations/{org}/invoices/{id}/checkout → {paymentId, provider, checkoutUrl}
Cliente paga en la página del proveedor
Proveedor → POST /api/v1/payments/webhooks/stripe | GET/POST .../nuvei   (público, autenticado por firma/checksum)
payments: PENDING → SUCCEEDED | EXPIRED  → avisa a integraciones (instalación ACTIVE/REJECTED) y facturación (factura PAID)
```

- Contexto nuevo `payments` (esquema `payments`, V16). `payments.api.PaymentsApi` (iniciar cobro) y `PaymentSettlementListener` (aviso de liquidación) son el único contrato con otros contextos; integraciones y facturación implementan el listener, no hay ciclos.
- **Idempotencia:** un solo cobro abierto por (propósito, referencia) y un solo cobro exitoso por referencia (índices únicos parciales). Repetir la solicitud devuelve el mismo enlace. La clave idempotente enviada a Stripe es el id del cobro.
- **Entrega al menos una vez:** el cobro se liquida en su transacción y luego se avisa a los contextos; si un oyente falla, el webhook devuelve 5xx (el proveedor reintenta) y un planificador (`management.payments.retry-interval`) reintenta los avisos pendientes. Los oyentes son idempotentes.
- **Importe y moneda** del evento se comparan con lo cobrado; si no coinciden no se liquida y se audita `payment.amount_mismatch` (FAILURE).
- **Pago tardío** (cobro ya expirado/cancelado que luego se paga): no activa nada; se audita `payment.late_success` / `integration.install.payment_orphan` / `billing.invoice.payment_orphan` para **conciliación y reembolso manual**.
- Un intento **rechazado** no cierra el cobro (el cliente puede reintentar en la misma página). Solo la **expiración** (Stripe) lo cierra y rechaza la instalación, que el tenant puede volver a solicitar. Nuvei no expira la página: el cobro queda PENDING hasta el DMN o hasta que un administrador rechace la instalación.
- Importe de activación de una integración = cuota de activación; si es 0, la primera cuota recurrente (el mes de activación no se factura de nuevo).

## Configuración (variables de entorno; secretos nunca en el repositorio)
| Variable | Uso |
|---|---|
| `PAYMENTS_ENABLED` | `true` activa cobros en línea. Falla el arranque si faltan credenciales de un proveedor habilitado |
| `PAYMENTS_DEFAULT_PROVIDER` | `STRIPE` o `NUVEI` (si no está habilitado, se usa el primero habilitado) |
| `PAYMENTS_SUCCESS_URL`, `PAYMENTS_CANCEL_URL` | A dónde vuelve el cliente (se agrega `?payment_id=`) |
| `STRIPE_ENABLED`, `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET` | Clave secreta (`sk_…`/restringida) y secreto del endpoint (`whsec_…`) |
| `STRIPE_API_VERSION`, `STRIPE_BASE_URL` | Opcionales (versión fija de API; base para pruebas) |
| `NUVEI_ENABLED`, `NUVEI_MERCHANT_ID`, `NUVEI_MERCHANT_SITE_ID`, `NUVEI_SECRET_KEY` | Credenciales del comercio |
| `NUVEI_PAYMENT_PAGE_URL` | `[VERIFICAR]` URL de la página de pago (por defecto sandbox) |
| `NUVEI_NOTIFY_URL` | URL pública de este backend: `https://<host>/api/v1/payments/webhooks/nuvei` |
| `NUVEI_DEFAULT_COUNTRY`, `NUVEI_FALLBACK_EMAIL` | La página exige país y correo del pagador |
| `NUVEI_HASH`, `NUVEI_CHECKSUM_INCLUDE_ITEM_NAMES` | `SHA-256` (o `MD5` según el sitio) y ajuste del checksum de la solicitud |

### Stripe (dashboard)
1. Crear el endpoint `https://<host>/api/v1/payments/webhooks/stripe` con los eventos `checkout.session.completed`, `checkout.session.async_payment_succeeded`, `checkout.session.async_payment_failed`, `checkout.session.expired`.
2. Copiar su secreto a `STRIPE_WEBHOOK_SECRET`. Local: `stripe listen --forward-to localhost:8080/api/v1/payments/webhooks/stripe`.

### Nuvei
1. Configurar en el comercio el DMN hacia `NUVEI_NOTIFY_URL` y permitir en el WAF/Caddy solo los rangos IP de Nuvei publicados en su documentación.
2. Probar primero en sandbox.

## Seguridad
- Webhooks **públicos pero autenticados**: la firma (Stripe, HMAC-SHA256 con tolerancia de 5 min y comparación en tiempo constante, admite varias `v1` por rotación) o el `advanceResponseChecksum` (Nuvei) se valida **antes** de tocar la base. Sin firma válida: 400 y sin efectos. No se registra el cuerpo ni las cabeceras. Exentos del rate limit por IP (la validación es barata); limitar por IP en el borde.
- Scope nuevo `invoices:pay` (cliente de tenant) para `POST /organizations/{id}/invoices/{invoiceId}/checkout`; la organización del token debe coincidir con la de la URL y las facturas ajenas responden 404. **Asignar el scope al cliente de la aplicación del tenant en Keycloak** (la definición ya está en el realm).
- No se persiste el correo del pagador ni datos de tarjeta; solo ids del proveedor y la URL de pago. Los errores del proveedor se devuelven como 502 genérico.
- Auditoría: `payment.checkout.started`, `payment.settled`, `payment.attempt_declined`, `payment.amount_mismatch`, `payment.late_success`, `integration.install.payment_settled|failed`, `billing.invoice.paid` (actor SYSTEM `payments`/`payments:<proveedor>`).

## `[VERIFICAR]` (no confirmado contra documentación oficial/sandbox)
- **Stripe:** el algoritmo de `Stripe-Signature` (t=, v1=, HMAC-SHA256 de `t.cuerpo`) se implementó de memoria (la página de webhooks no se pudo consultar); validar con `stripe listen`/evento de prueba. Los parámetros de creación de la sesión sí se contrastaron con la referencia de la API.
- **Nuvei:** el checksum del DMN (`secreto + totalAmount + currency + responseTimeStamp + ppp_TransactionID + Status + productId`, SHA-256) está en su documentación, pero la página tiene un ejemplo inconsistente. **No se encontró** en la documentación consultada: el checksum de la *solicitud* a la página de pago (se implementó el orden clásico `secreto + merchant_id + currency + total_amount + item_name_1 + item_amount_1 + item_quantity_1 + time_stamp`; si el sandbox lo rechaza, probar `NUVEI_CHECKSUM_INCLUDE_ITEM_NAMES=false`), las URL base de sandbox/producción, el método HTTP/formato exacto del DMN (se aceptan GET y POST form) y el significado de `Status=SUCCESS`.
- Respuesta esperada por Nuvei a los DMN de pago y política de reintentos: no documentadas; se responde `200 OK`.
- Una carrera de doble solicitud dentro de la transacción de instalación puede abortar esa transacción (se reintenta); el caso normal está cubierto por la consulta previa.

## Reembolsos
`POST /api/v1/platform/payments/{id}/refunds` (scope `payments:refund`, solo ADMIN). Cuerpo: `amountMinor` (opcional: por defecto lo que queda por devolver), `reason` (5–300), `requestKey` (8–100, `[A-Za-z0-9_-]`) y `approvalId`.
- **Aprobación de dos personas obligatoria** (`action=payment.refund`, `targetType=payment`, `targetId=<paymentId>`); se consume una sola vez, y solo al crear el reembolso (reintentar con la misma `requestKey` no la vuelve a pedir).
- **Idempotente** por (cobro, `requestKey`): repetir devuelve el mismo reembolso y no llama al proveedor de nuevo. Stripe recibe `Idempotency-Key = id del reembolso`.
- Solo cobros `SUCCEEDED`; la suma de reembolsos vigentes (PENDING/SUCCEEDED/MANUAL_REQUIRED) nunca supera lo cobrado, verificado bajo `SELECT ... FOR UPDATE` del cobro. Un reembolso `FAILED` libera su monto.
- **Stripe**: automático (`POST /v1/refunds` con `payment_intent`). Rechazo definitivo (4xx) → `FAILED` con el código; error de red/5xx → 502 y queda `PENDING`: reintentar con la misma `requestKey`, o lo cierra la conciliación.
- **Nuvei** (y Stripe sin `payment_intent`): `MANUAL_REQUIRED`. Se devuelve en el panel del proveedor y **otra persona** confirma con `POST /api/v1/platform/payments/refunds/{refundId}/confirm-manual` (`providerRefundId`).
- Un reembolso **no** cambia el estado de la factura ni de la instalación (decisión comercial aparte).
- Auditoría: `payment.refund.requested|succeeded|failed|manual_required|manual_confirmed`.
- Consulta: `GET /api/v1/platform/payments` (filtros `organizationId`, `status`, `provider`, `olderThanMinutes`, `cursor`, `limit`), `/{id}`, `/{id}/refunds` (scope `payments:read`: soporte, facturación y admin).

## Conciliación automática
`PaymentReconciliationScheduler` (cada `management.payments.reconcile-interval`, 10 min) revisa cobros `PENDING` con más de `management.payments.reconcile-after` (15 min):
- **Stripe**: `GET /v1/checkout/sessions/{id}` → pagada ⇒ aplica el mismo evento que el webhook (idempotente); expirada ⇒ `EXPIRED`; abierta ⇒ no hace nada. También consulta reembolsos `PENDING` (`GET /v1/refunds/{id}`).
- **Nuvei**: sin consulta implementada → se cuenta como `unsupported`; revisión manual con `GET /api/v1/platform/payments?status=PENDING&olderThanMinutes=15`.
- Si el proveedor falla, se omite y se reintenta en el siguiente ciclo. Ejecución manual: `POST /api/v1/platform/payments/reconcile` (`payments:refund`), devuelve `checked/settled/expired/unsupported/refundsUpdated`.
- No es conciliación contra extractos bancarios/liquidaciones: eso sigue pendiente.

## Pendiente
Conciliación contra extractos de liquidación del proveedor, reembolso automático y consulta de estado en Nuvei (API no confirmada), suscripciones recurrentes automáticas del proveedor, pruebas end-to-end en sandbox. Los reembolsos y la conciliación Stripe **no se han ejecutado contra Stripe** (sin sandbox disponible).


## Conciliación contra el extracto de liquidación (V21)
`POST /api/v1/platform/payments/settlement-reconciliations` (scope `payments:reconcile`) recibe `{provider, periodFrom, periodTo, lines:[{providerReference, amountMinor, currency}]}` y compara con nuestros cobros `SUCCEEDED`:
`UNKNOWN_PAYMENT` (liquidado por el proveedor y ausente aquí), `MISSING_IN_SETTLEMENT` (cobrado aquí y ausente en el extracto del periodo), `AMOUNT_MISMATCH`, `CURRENCY_MISMATCH`, `DUPLICATE_LINE`. Guarda la corrida y las discrepancias, no el extracto completo. Solo **informa**; no corrige cobros.
- La referencia debe ser la que guardamos en `providerReference`: Stripe = `payment_intent`; Nuvei = `transactionid`/`ppp_transactionid`. Al exportar el extracto de Stripe (balance transactions) hay que mapear su `source`/PaymentIntent a esa referencia **[VERIFICAR con un extracto real]**.
- Importación manual por un operador (JSON). La descarga automática desde Stripe/Nuvei no está implementada.
- Reembolsos y comisiones no se concilian aquí (solo líneas de cobro con importe positivo).
