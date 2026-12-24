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
- **Entrega al menos una vez:** el cobro se liquida en su transacción y luego se avisa a los contextos; si un oyente falla, el webhook pide un reintento (Stripe: 5xx; Nuvei: 409, porque con 5xx deja de reintentar) y un planificador (`management.payments.retry-interval`) reintenta los avisos pendientes. Los oyentes son idempotentes.
- **Importe y moneda** del evento se comparan con lo cobrado; si no coinciden no se liquida y se audita `payment.amount_mismatch` (FAILURE).
- **Pago tardío** (cobro ya expirado/cancelado que luego se paga): no activa nada; se audita `payment.late_success` / `integration.install.payment_orphan` / `billing.invoice.payment_orphan` para **conciliación y reembolso manual**.
- Un intento **rechazado** no cierra el cobro (el cliente puede reintentar en el mismo enlace). Cierra el cobro la **expiración** (Stripe: sesión; Nuvei: `status 5` del Link to Pay, que expira a la hora de `PAYMENTS_CHECKOUT_TTL`) y rechaza la instalación, que el tenant puede volver a solicitar.
- Importe de activación de una integración = cuota de activación; si es 0, la primera cuota recurrente (el mes de activación no se factura de nuevo).

## Pago con tarjeta: un intento a la vez
Paymentez no tiene clave de idempotencia, así que repetir un `debit` es cobrar otra vez. Antes de llamar se guarda `card_attempt_at` (V37) y, mientras el intento no tenga resultado, otro pago con tarjeta o por enlace del mismo concepto responde 409.
- **Se libera** si el proveedor lo rechaza o si no hubo conexión (la petición no salió).
- **Se mantiene** ante un timeout, un corte o un 5xx (el cobro pudo hacerse) y mientras esté en revisión o esperando el 3DS. Lo resuelven el webhook o la conciliación; sin noticias se libera a las 48 h, el plazo en que Nuvei reintenta sus avisos.
- Dos transacciones aprobadas para el mismo cobro se auditan como `payment.duplicate_success` (FAILURE): hay que devolver una.

## Cobro con tarjeta de Nuvei: qué se usa en cada caso
Nuvei no permite pedir la tarjeta en un formulario propio sin certificación **PCI DSS**. La tarjeta se escribe siempre en un formulario suyo, dentro del portal.

| Caso | Formulario | Quién hace el 3DS | Se guarda la tarjeta |
|---|---|---|---|
| Pago único | Checkout (ventana) | Nuvei, con OTP si el banco lo pide | No |
| Primera cuota de una suscripción | Tokenización alojada + débito con token | Management y el portal | Sí, para renovar |
| Renovaciones | Ninguno (el cliente no está) | No aplica | Ya guardada |
| Formulario propio (`pay-card`) | **En pausa**: 409 hasta activar `NUVEI_PCI_DIRECT_CARD_ENABLED` con la certificación | | |

**Pago único.** `POST …/invoices/{id}/checkout-modal` crea la orden y devuelve la `reference` que abre la ventana. Al terminar, `POST …/payments/{id}/confirm` consulta la transacción a Nuvei: lo que diga el navegador nunca basta. Si el cliente cierra la página, liquida el webhook.

**Suscripción.**
1. `GET …/invoices/{id}/auto-renewal` dice qué se aceptaría (importe y período), o 404 si esa factura no se renueva sola.
2. El portal muestra el formulario de Nuvei y la aceptación expresa. `POST` a la misma ruta guarda esa aceptación (importe, período, versión del texto, quién, cuándo y desde qué IP) y cobra la primera cuota **con 3DS**.
3. Si responde `AUTHENTICATION_REQUIRED`, el portal muestra `threeDs.html` y continúa con `POST …/payments/{id}/3ds`: `METHOD` a los 5 s, `CHALLENGE` con el `cres` del banco. El HTML del banco se pinta en `GET /api/v1/payments/nuvei/3ds-frame` (dominio de la API) para que no alcance la sesión del portal.
4. Al aprobarse queda `ACTIVE`. El token se guarda cifrado (AES-GCM) y se borra al desactivarla.

**Renovación** (`AutoRenewalScheduler`, cada 15 min):
- Avisa por correo `BILLING_RENEWAL_NOTICE_BEFORE` antes (3 días).
- Al vencer el período emite la factura, la cobra y extiende la suscripción.
- Si la rechazan, reintenta a los 1, 2 y 3 días; después queda `FAILED` y se avisa al cliente.
- Nunca cobra más de lo aceptado: si cambia el plan o el precio queda `FAILED` (`consent_required`) hasta que el cliente acepte de nuevo.
- Con un cobro de resultado desconocido no vuelve a cobrar; a los 7 días queda `FAILED` (`unresolved_charge`) para revisarlo a mano.
- Una renovación fallida **no suspende** la suscripción, y desactivar la renovación **no cancela** el plan.
- Solo hay períodos `MONTH` y `YEAR` en el catálogo de planes; 3 y 6 meses exigen añadirlos ahí.

**OTP:** no se implementa en este flujo. Una tarjeta que lo pida se rechaza y el cliente puede usar el pago único, donde Nuvei sí lo resuelve.

**`[VERIFICAR]` con Nuvei:** nada de esto se ha probado contra Nuvei real, solo con un simulador que sigue su documentación. Falta confirmar que la cuenta tiene 3DS y cobros recurrentes con token (sin CVC ni 3DS) habilitados.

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
| `NUVEI_JS_ENV`, `NUVEI_CLIENT_APP_CODE`, `NUVEI_CLIENT_APP_KEY` | SDK JS del navegador: `prod` en producción y credenciales CLIENT. Sin ellas no hay pago con tarjeta, solo enlace |
| `NUVEI_PCI_DIRECT_CARD_ENABLED` | `false`. Solo `true` con la certificación PCI DSS: reactiva el formulario propio |
| `NUVEI_REVERSAL_CUTOFFS` | Cierres diarios de los adquirentes, hora de Guayaquil (`17:00,17:50`) |
| `BILLING_RENEWAL_NOTICE_BEFORE` | Antelación del aviso de renovación (`P3D`) |
| `NUVEI_VAT_PERCENT` | IVA % (15). El importe cobrado se asume con IVA incluido; se envía `vat`/`taxable_amount` a Nuvei |
| `NUVEI_FALLBACK_EMAIL` | Correo del pagador si la solicitud no trae uno (Link to Pay lo exige) |

### Stripe (dashboard)
1. Crear el endpoint `https://<host>/api/v1/payments/webhooks/stripe` con los eventos `checkout.session.completed`, `checkout.session.async_payment_succeeded`, `checkout.session.async_payment_failed`, `checkout.session.expired`.
2. Copiar su secreto a `STRIPE_WEBHOOK_SECRET`. Local: `stripe listen --forward-to localhost:8080/api/v1/payments/webhooks/stripe`.

### Nuvei
1. Entregar a Nuvei la URL de callback `https://<API_HOST>/api/v1/payments/webhooks/nuvei` (la aprobada es `status: 1` + `status_detail: 3`). Si se limita por IP en Caddy (`NUVEI_WEBHOOK_CIDRS`), pedir a Nuvei sus IP de origen; la autenticidad la da `transaction.stoken`. Se aceptan los dos algoritmos de Paymentez: HMAC-SHA256 (por defecto en las cuentas nuevas) y MD5.
2. Probar primero en sandbox.

## Seguridad
- Webhooks **públicos pero autenticados**: la firma (Stripe, HMAC-SHA256 con tolerancia de 5 min y comparación en tiempo constante, admite varias `v1` por rotación) o el `advanceResponseChecksum` (Nuvei) se valida **antes** de tocar la base. Sin firma válida: 400 (203 en Nuvei, el código que documenta) y sin efectos. No se registra el cuerpo ni las cabeceras. Exentos del rate limit por IP (la validación es barata); limitar por IP en el borde.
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
- **Reverso por API solo antes del cierre del adquirente:** Medianet 17:00 y DataFast 17:50 (Guayaquil). Un pago posterior al cierre se puede reversar hasta el cierre del día siguiente. Nuvei no dice qué adquirente procesó cada pago, así que manda el cierre más temprano. Pasado el cierre el reembolso queda `MANUAL_REQUIRED`: se pide al banco y se confirma con `confirm-manual`.
- **Reembolso sin idempotencia:** Paymentez no tiene clave de idempotencia. Solo se reembolsa el **total**; antes y después del `POST /v2/transaction/refund/` se consulta `GET /v2/transaction/{id}` (`status_detail 7` = reembolsada): ya reembolsada → éxito sin repetir la llamada; resultado desconocido (5xx/timeout) → `PENDING` con el id de transacción y el conciliador lo resuelve (reembolsada → `SUCCEEDED`; sigue aprobada pasados los minutos de `reconcile-after` → `FAILED refund_not_applied` para solicitar otro). Los parciales se rechazan (`partial_refund_not_supported`).

## Factura electrónica (SRI) de cada cobro
Apagada por defecto (`BILLING_EINVOICING_ENABLED=false`). Encendida:
1. El dueño de la organización registra sus **datos fiscales** (`PUT /api/v1/organizations/{id}/billing-profile`). Sin ellos `checkout` y `pay-card` responden 409 `billing_profile_required`.
2. Al quedar la factura `PAID` se anota la factura electrónica en `billing.tax_document`, en la misma transacción. Un fallo de facturación nunca afecta al cobro.
3. Un planificador (cada 30 s, una sola réplica) la envía a `einvoicing` (`POST /api/v1/invoices`) y consulta hasta que el SRI responde. **`einvoicing` envía el XML y el RIDE al correo del cliente** (necesita `RESEND_API_KEY` y `MAIL_FROM` en esa app). El comprobante de pago de Management se sigue enviando aparte.

| Variable | Uso |
|---|---|
| `BILLING_EINVOICING_BASE_URL` | URL interna de `einvoicing` |
| `BILLING_EINVOICING_ORGANIZATION_ID` | Organización STUVVION en Management: la emisora |
| `BILLING_EINVOICING_EMISSION_POINT_ID` | Punto de emisión creado en `einvoicing` para esa organización |
| `BILLING_EINVOICING_VAT_PERCENT` | IVA incluido en los precios (15) |

- **Requisitos en `einvoicing`:** la organización STUVVION suscrita a la app de facturación, emisor con certificado vigente y punto de emisión activo. Management firma su propio token (emisor `stuvvion-management-service`, 2 min, `org_id` de STUVVION, sin scopes ni rol): no hay que crear una cuenta de servicio.
- **Estados:** `PENDING` (por enviar o esperando datos fiscales), `SENT`, `AUTHORIZED`, `REJECTED`, `CANCELLED` (devuelto antes de emitir), `VOID_REQUIRED` (devuelto con la factura ya enviada), `VOIDED`.
- **Reintentos:** la fecha y el comprador se guardan antes de enviar. Si el resultado es incierto se repite la misma solicitud con la misma `Idempotency-Key`; si `einvoicing` la rechazó sin crear nada (certificado, suscripción…) se reintenta con datos frescos. Espera de 1 min a 1 h.
- **Datos no válidos (422):** `REJECTED`; al corregir los datos fiscales se vuelve a emitir. Si la rechazó el SRI, la reemite el equipo: `POST /api/v1/platform/billing/tax-documents/{invoiceId}/reissue` (`billing:write`).
- **Reembolso total:** la anulación ante el SRI es manual (portal, con aceptación del receptor). Consultar `GET /api/v1/platform/billing/tax-documents?status=VOID_REQUIRED` y registrar con `POST …/{invoiceId}/voided`. Si no trae `externalId`, el envío quedó incierto: buscarla en `einvoicing`.
- **Redondeo `[VERIFICAR con contabilidad]`:** el precio incluye el IVA y el SRI trabaja con 2 decimales, así que algunos importes (p. ej. 80,00) no equivalen a base + 15 %. Se emite el total posible más cercano sin superar lo cobrado: como máximo **1 centavo menos**.
- **Forma de pago:** `19` (tarjeta de crédito) en cobros en línea y `20` en pagos registrados a mano.
- **No cubierto:** cobros en otra moneda que no sea USD y la cuota de activación de integraciones (no genera factura de Management).
- **NO VERIFICADO:** no se ha emitido ninguna factura real ni en el ambiente de pruebas del SRI desde Management. Probado con el contrato HTTP simulado.

## Conciliación automática
`PaymentReconciliationScheduler` (cada `management.payments.reconcile-interval`, 10 min) revisa cobros `PENDING` con más de `management.payments.reconcile-after` (15 min):
- **Stripe**: `GET /v1/checkout/sessions/{id}` → pagada ⇒ aplica el mismo evento que el webhook (idempotente); expirada ⇒ `EXPIRED`; abierta ⇒ no hace nada. También consulta reembolsos `PENDING` (`GET /v1/refunds/{id}`).
- **Nuvei, tarjeta en revisión**: `GET ccapi /v2/transaction/{id}/` con el id que devolvió el intento; aprobada ⇒ se liquida, rechazada ⇒ el cliente puede reintentar.
- **Nuvei, Link to Pay o intento cuya respuesta se perdió**: Paymentez solo consulta por id de transacción → se cuenta como `unsupported`; revisión manual con `GET /api/v1/platform/payments?status=PENDING&olderThanMinutes=15`.
- Si el proveedor falla, se omite y se reintenta en el siguiente ciclo. Ejecución manual: `POST /api/v1/platform/payments/reconcile` (`payments:refund`), devuelve `checked/settled/expired/unsupported/refundsUpdated`.
- No es conciliación contra extractos bancarios/liquidaciones: eso sigue pendiente.

## Pendiente
Conciliación contra extractos de liquidación del proveedor, pruebas end-to-end en sandbox. Los reembolsos y la conciliación Stripe **no se han ejecutado contra Stripe** (sin sandbox disponible).


## Conciliación contra el extracto de liquidación (V21)
`POST /api/v1/platform/payments/settlement-reconciliations` (scope `payments:reconcile`) recibe `{provider, periodFrom, periodTo, lines:[{providerReference, amountMinor, currency}]}` y compara con nuestros cobros `SUCCEEDED`:
`UNKNOWN_PAYMENT` (liquidado por el proveedor y ausente aquí), `MISSING_IN_SETTLEMENT` (cobrado aquí y ausente en el extracto del periodo), `AMOUNT_MISMATCH`, `CURRENCY_MISMATCH`, `DUPLICATE_LINE`. Guarda la corrida y las discrepancias, no el extracto completo. Solo **informa**; no corrige cobros.
- La referencia debe ser la que guardamos en `providerReference`: Stripe = `payment_intent`; Nuvei = `transactionid`/`ppp_transactionid`. Al exportar el extracto de Stripe (balance transactions) hay que mapear su `source`/PaymentIntent a esa referencia **[VERIFICAR con un extracto real]**.
- Importación manual por un operador (JSON). La descarga automática desde Stripe/Nuvei no está implementada.
- Reembolsos y comisiones no se concilian aquí (solo líneas de cobro con importe positivo).

## Corregir un cobro y volver a generarlo

- **Cobro por pasarela:** se anula reembolsando el total (ventana de 48 h). La factura pasa a `VOID`, su factura electrónica queda cancelada o `VOID_REQUIRED` (anular en el portal del SRI) y el período queda libre.
- **Factura marcada pagada a mano:** se anula con `POST /api/v1/platform/billing/invoices/{id}/void`, con los mismos efectos.
- **Pagada sin factura electrónica** (la función estaba apagada): `POST /api/v1/platform/billing/tax-documents/{invoiceId}/emit` (requiere `BILLING_EINVOICING_ENABLED=true` y datos fiscales del cliente).
- El período en curso se vuelve a generar con la factura anticipada (`advance=true` y organización).
