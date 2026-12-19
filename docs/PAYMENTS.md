> **Nota 2026-11-26 (ADR-006):** ya no existe Keycloak ni ningún otro proveedor de identidad externo; lo que este documento diga sobre él es histórico. Las cuentas de servicio las emite Management (`SERVICE_ACCOUNTS.md`).

# Cobros en línea: Stripe y Nuvei

Estado: **código nuevo, sin compilar ni probado contra Stripe/Nuvei reales.** Los puntos `[VERIFICAR]` deben validarse en sandbox antes de producción. Por defecto todo está **desactivado** (`PAYMENTS_ENABLED=false`) y el sistema se comporta como antes (confirmación manual).

## Cómo funciona
Ambos proveedores usan **página de pago alojada**: el cliente paga en Stripe/Nuvei, nunca en STUVVION (no se tocan ni guardan datos de tarjeta). El resultado llega **por webhook**, que es lo único que activa o marca como pagado; la redirección del navegador solo es cosmética.

```
App (token del tenant) → POST /api/v1/integrations/{key}/installs   → 201 {status: PENDING_PAYMENT, checkoutUrl}
Tenant                 → POST /api/v1/organizations/{org}/invoices/{id}/checkout → {paymentId, provider, checkoutUrl}
Cliente paga en la página del proveedor
Proveedor → POST /api/v1/payments/webhooks/stripe | POST .../nuvei   (público, autenticado por firma / stoken)
payments: PENDING → SUCCEEDED | EXPIRED  → avisa a integraciones (instalación ACTIVE/REJECTED) y facturación (factura PAID)
```

- Contexto nuevo `payments` (esquema `payments`, V16). `payments.api.PaymentsApi` (iniciar cobro) y `PaymentSettlementListener` (aviso de liquidación) son el único contrato con otros contextos; integraciones y facturación implementan el listener, no hay ciclos.
- **Idempotencia:** un solo cobro abierto por (propósito, referencia) y un solo cobro exitoso por referencia (índices únicos parciales). Repetir la solicitud devuelve el mismo enlace. La clave idempotente enviada a Stripe es el id del cobro.
- **Entrega al menos una vez:** el cobro se liquida en su transacción y luego se avisa a los contextos; si un oyente falla, el webhook devuelve 5xx (el proveedor reintenta) y un planificador (`management.payments.retry-interval`) reintenta los avisos pendientes. Los oyentes son idempotentes.
- **Importe y moneda** del evento se comparan con lo cobrado; si no coinciden no se liquida y se audita `payment.amount_mismatch` (FAILURE).
- **Pago tardío** (cobro ya expirado/cancelado que luego se paga): no activa nada; se audita `payment.late_success` / `integration.install.payment_orphan` / `billing.invoice.payment_orphan` para **conciliación y reembolso manual**.
- Un intento **rechazado** no cierra el cobro (el cliente puede reintentar en el mismo enlace). Cierra el cobro la **expiración** (Stripe: sesión; Nuvei: `status 5` del Link to Pay, que expira a la hora de `PAYMENTS_CHECKOUT_TTL`) y rechaza la instalación, que el tenant puede volver a solicitar.
- Importe de activación de una integración = cuota de activación; si es 0, la primera cuota recurrente (el mes de activación no se factura de nuevo).

## Configuración (variables de entorno; secretos nunca en el repositorio)
| Variable | Uso |
|---|---|
| `PAYMENTS_ENABLED` | `true` activa cobros en línea. Falla el arranque si faltan credenciales de un proveedor habilitado |
| `PAYMENTS_DEFAULT_PROVIDER` | `STRIPE` o `NUVEI` (si no está habilitado, se usa el primero habilitado) |
| `PAYMENTS_SUCCESS_URL`, `PAYMENTS_CANCEL_URL` | A dónde vuelve el cliente (se agrega `?payment_id=`) |
| `STRIPE_ENABLED`, `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET` | Clave secreta (`sk_…`/restringida) y secreto del endpoint (`whsec_…`) |
| `STRIPE_API_VERSION`, `STRIPE_BASE_URL` | Opcionales (versión fija de API; base para pruebas) |
| `NUVEI_ENABLED`, `NUVEI_APP_CODE`, `NUVEI_APP_KEY` | Nuvei Ecuador = **Paymentez**: credenciales SERVER (application code y app key) |
| `NUVEI_LINK_TO_PAY_BASE_URL`, `NUVEI_CARDS_BASE_URL` | Hosts de Link to Pay (`noccapi-*`) y de reembolsos de tarjeta (`ccapi-*`); por defecto staging |
| `NUVEI_VAT_PERCENT` | IVA % (15). El importe cobrado se asume con IVA incluido; se envía `vat`/`taxable_amount` a Nuvei |
| `NUVEI_FALLBACK_EMAIL` | Correo del pagador si la solicitud no trae uno (Link to Pay lo exige) |

### Stripe (dashboard)
1. Crear el endpoint `https://<host>/api/v1/payments/webhooks/stripe` con los eventos `checkout.session.completed`, `checkout.session.async_payment_succeeded`, `checkout.session.async_payment_failed`, `checkout.session.expired`.
2. Copiar su secreto a `STRIPE_WEBHOOK_SECRET`. Local: `stripe listen --forward-to localhost:8080/api/v1/payments/webhooks/stripe`.

### Nuvei
1. Entregar a Nuvei la URL de callback `https://<API_HOST>/api/v1/payments/webhooks/nuvei` (la aprobada es `status: 1` + `status_detail: 3`). Si se limita por IP en Caddy (`NUVEI_WEBHOOK_CIDRS`), pedir a Nuvei sus IP de origen; la autenticidad la da `transaction.stoken`.
2. Probar primero en sandbox.

## Seguridad
- Webhooks **públicos pero autenticados**: la firma (Stripe, HMAC-SHA256 con tolerancia de 5 min y comparación en tiempo constante, admite varias `v1` por rotación) o el `advanceResponseChecksum` (Nuvei) se valida **antes** de tocar la base. Sin firma válida: 400 y sin efectos. No se registra el cuerpo ni las cabeceras. Exentos del rate limit por IP (la validación es barata); limitar por IP en el borde.
- Scope nuevo `invoices:pay` (cliente de tenant) para `POST /organizations/{id}/invoices/{invoiceId}/checkout`; la organización del token debe coincidir con la de la URL y las facturas ajenas responden 404. **Asignar el scope al cliente de la aplicación del tenant en Keycloak** (la definición ya está en el realm).
- No se persiste el correo del pagador ni datos de tarjeta; solo ids del proveedor y la URL de pago. Los errores del proveedor se devuelven como 502 genérico.
- Auditoría: `payment.checkout.started`, `payment.settled`, `payment.attempt_declined`, `payment.amount_mismatch`, `payment.late_success`, `integration.install.payment_settled|failed`, `billing.invoice.paid` (actor SYSTEM `payments`/`payments:<proveedor>`).

## `[VERIFICAR]` (no confirmado contra documentación oficial/sandbox)
- **Stripe:** el algoritmo de `Stripe-Signature` (t=, v1=, HMAC-SHA256 de `t.cuerpo`) se implementó de memoria (la página de webhooks no se pudo consultar); validar con `stripe listen`/evento de prueba. Los parámetros de creación de la sesión sí se contrastaron con la referencia de la API.
- **Nuvei (Paymentez) — validado contra STAGING el 2026-12-19** (credenciales de prueba, sin guardarlas): `init_order` con `vat`/`taxable_amount` aceptado y el importe se interpreta **con IVA incluido** (total 115 = 100 + 15); pago con la tarjeta de prueba aprobado (`status success`, `status_detail 3`, `authorization_code` presente); reembolso total de esa transacción de Link to Pay con `POST ccapi /v2/transaction/refund/` correcto y la consulta posterior muestra `status_detail 7`; un segundo reembolso devuelve HTTP 200 con `status: failure` (`Invalid Status`), por eso el adaptador consulta antes de llamar. **NO verificado:** el formato exacto del webhook real (staging no puede llamar a nuestro servidor desde aquí; el `stoken` se probó solo con el ejemplo de la documentación) — validarlo con el primer callback real.
- Respuesta esperada por Nuvei a los DMN de pago y política de reintentos: no documentadas; se responde `200 OK`.
- Una carrera de doble solicitud dentro de la transacción de instalación puede abortar esa transacción (se reintenta); el caso normal está cubierto por la consulta previa.

## Reembolsos
`POST /api/v1/platform/payments/{id}/refunds` (scope `payments:refund`, solo ADMIN). Cuerpo: `amountMinor` (opcional: por defecto lo que queda por devolver), `reason` (5–300), `requestKey` (8–100, `[A-Za-z0-9_-]`) y `approvalId`.
- **Aprobación de dos personas obligatoria** (`action=payment.refund`, `targetType=payment`, `targetId=<paymentId>`); se consume una sola vez, y solo al crear el reembolso (reintentar con la misma `requestKey` no la vuelve a pedir).
- **Idempotente** por (cobro, `requestKey`): repetir devuelve el mismo reembolso y no llama al proveedor de nuevo. Stripe recibe `Idempotency-Key = id del reembolso`.
- Solo cobros `SUCCEEDED`; la suma de reembolsos vigentes (PENDING/SUCCEEDED/MANUAL_REQUIRED) nunca supera lo cobrado, verificado bajo `SELECT ... FOR UPDATE` del cobro. Un reembolso `FAILED` libera su monto.
- **Stripe**: automático (`POST /v1/refunds` con `payment_intent`). Rechazo definitivo (4xx) → `FAILED` con el código; error de red/5xx → 502 y queda `PENDING`: reintentar con la misma `requestKey`, o lo cierra la conciliación.
- **Nuvei**: reembolso automático (total o parcial) con `transaction.id` guardado como `providerReference`. Paymentez no ofrece idempotencia ni consulta de reembolsos: un 4xx o `status != success` queda `FAILED`; un 5xx o corte de red lanza error y no marca nada. Stripe sin `payment_intent`: `MANUAL_REQUIRED`. Otra persona confirma los manuales con `POST /api/v1/platform/payments/refunds/{refundId}/confirm-manual` (`providerRefundId`).
- Un reembolso **no** cambia el estado de la factura ni de la instalación (decisión comercial aparte).
- Auditoría: `payment.refund.requested|succeeded|failed|manual_required|manual_confirmed`.
- Consulta: `GET /api/v1/platform/payments` (filtros `organizationId`, `status`, `provider`, `olderThanMinutes`, `cursor`, `limit`), `/{id}`, `/{id}/refunds` (scope `payments:read`: soporte, facturación y admin).

## Comprobante al cliente y reembolsos (Nuvei Ecuador)
- **Comprobante:** tras un pago aprobado se envía al correo del pagador (el de la solicitud de cobro) un correo de marca con descripción, importe, fecha, **ID de transacción** y **código de autorización** (requisito de Nuvei). El `authorization_code` llega en el webhook y se guarda en `payments.payment` (V31). Un fallo de correo no rechaza el webhook: el planificador de reintentos lo reenvía (`receipt_sent_at` garantiza un solo envío).
- **Ventana de reembolso:** `PAYMENTS_REFUND_WINDOW` (por defecto y máximo **48 h** desde el pago): es el plazo para anular la factura ante el SRI. Pasado el plazo la solicitud se rechaza (sin gastar la aprobación) y debe resolverse con anulación de factura / nota de crédito.
- **Reembolso sin idempotencia:** Paymentez no tiene clave de idempotencia. Solo se reembolsa el **total**; antes y después del `POST /v2/transaction/refund/` se consulta `GET /v2/transaction/{id}` (`status_detail 7` = reembolsada): ya reembolsada → éxito sin repetir la llamada; resultado desconocido (5xx/timeout) → `PENDING` con el id de transacción y el conciliador lo resuelve (reembolsada → `SUCCEEDED`; sigue aprobada pasados los minutos de `reconcile-after` → `FAILED refund_not_applied` para solicitar otro). Los parciales se rechazan (`partial_refund_not_supported`).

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
