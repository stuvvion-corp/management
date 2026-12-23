> **Nota 2026-11-26 (ADR-006):** ya no existe Keycloak ni ningún otro proveedor de identidad externo; lo que este documento diga sobre él es histórico. Las cuentas de servicio las emite Management (`SERVICE_ACCOUNTS.md`).

# API REST v1

Base: `https://<API_HOST>` (local: `http://localhost:8080`). JSON. Auth: `Authorization: Bearer <JWT>` (audiencia `stuvvion-management`). Errores: `application/problem+json`. Cabecera opcional `X-Correlation-Id` (`[A-Za-z0-9._-]{1,64}`) se propaga a auditoría. Listados con **cursor** (`?limit=&cursor=`), sin offset. Mutaciones con `expectedVersion` (409 si cambió). Límite de tasa: 429 + `Retry-After`.
Documentación interactiva: **`/swagger-ui.html`** · JSON OpenAPI: **`/v3/api-docs`** (activas con `OPENAPI_ENABLED=true`).

## Endpoints y permisos
Scope requerido (los usuarios de plataforma lo obtienen por rol: S=support, B=billing, A=admin).
| Método y ruta | Scope | Roles |
|---|---|---|
| GET `/actuator/health/**` | público | – |
| GET `/api/v1/applications` | applications:read | S B A |
| POST `/api/v1/organizations` · PATCH `/{id}/status` | organizations:write | A |
| GET `/api/v1/organizations` · `/{id}` | organizations:read | S B A |
| GET `/api/v1/entitlement-definitions` | entitlements:read / :platform / plans:read | S B A |
| GET `/api/v1/plans` · `/{planId}` (catálogo del tenant) | plans:read:tenant | tokens de tenant |
| GET `/api/v1/platform/plans` · `/{planId}` · `/{planId}/versions/{versionId}` | plans:read | S B A |
| POST `/api/v1/platform/plans` · POST/PATCH versiones | plans:write | A |
| POST `.../versions/{v}/publish` · `/retire` | plans:publish | A (aprobador ≠ autor) |
| GET `/api/v1/platform/organizations/{org}/subscriptions` | subscriptions:read | S B A |
| POST ` ` · `/{id}/change-plan` · `/cancel` · `/suspend` · `/reactivate` | subscriptions:write | A |
| GET `/api/v1/organizations/{org}/entitlements?appKey=` | entitlements:read(:platform) | tenant / S B A (ETag/304) |
| POST `/api/v1/usage/events` (lote de 1 a 500 eventos) | usage:write | cuenta de servicio |
| GET `/api/v1/organizations/{id}/usage?appKey=&period=YYYY-MM` | usage:read(:platform) | tenant / S B A |
| GET `/api/v1/platform/usage/reconciliation` | usage:read:platform | S B A |
| PUT `/api/v1/platform/billing/rates` | billing:write | B A |
| POST `/api/v1/platform/billing/runs` · `/invoices/{id}/issue` · `/pay` · `/void` | billing:write | B A |
| GET `/api/v1/platform/billing/reconciliation` | billing:read | B A |
| GET `/api/v1/organizations/{org}/invoices` · `/{invoiceId}` | invoices:read(:platform) | tenant / S B A |
| GET `/api/v1/organizations/{org}/billing-profile` → `{required, profile}` | invoices:read(:platform) | tenant / S B A |
| PUT `/api/v1/organizations/{org}/billing-profile` `{idType: RUC/CEDULA/PASSPORT/FOREIGN_ID, idNumber, legalName, address, email}` | invoices:pay | dueño del tenant |
| GET `/api/v1/organizations/{org}/tax-documents` · `/{invoiceId}/pdf` | invoices:read(:platform) | tenant / S B A |
| GET `/api/v1/platform/billing/tax-documents?status=&limit=` | billing:read | B A |
| POST `/api/v1/platform/billing/tax-documents/{invoiceId}/reissue` · `/voided` | billing:write | B A |
| GET `/api/v1/audit-events` | audit:read | S A |

## Cómo probar
### 1. Swagger UI (usuario de plataforma)
1. Crear el primer administrador con el seed de arranque (ver `AUTHENTICATION.md`).
2. `POST /api/v1/auth/login` (y `/api/v1/auth/two-factor` si tiene TOTP) → copiar el `accessToken`.
3. Abrir `/swagger-ui.html` (solo con `OPENAPI_ENABLED=true`) → **Authorize** → pegar el token en `bearer`.

### 2. Cuenta de servicio (ingesta de consumo) con curl
```bash
TOKEN=$(curl -s -d grant_type=client_credentials -d client_id=stuvvion-stuvgraph \
  -d client_secret=$STUVVION_STUVGRAPH_SECRET http://localhost:8080/api/v1/oauth/token | jq -r .access_token)

curl -s -X POST http://localhost:8080/api/v1/usage/events \
 -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{
  "events":[{"eventId":"evt-0001","organizationId":"<UUID-org>","appKey":"stuvgraph",
  "metric":"api.requests","quantity":120,"unit":"request","occurredAt":"2026-11-14T10:00:00Z"}]}'
# Reenviar el mismo eventId NO duplica (idempotente).
```
### 3. Flujo mínimo de plataforma (con token de admin)
```bash
H="Authorization: Bearer $ADMIN_TOKEN"; J='Content-Type: application/json'; API=http://localhost:8080/api/v1
curl -X POST $API/organizations -H "$H" -H "$J" -d '{"slug":"acme","name":"Acme"}'
curl -X POST $API/platform/plans -H "$H" -H "$J" -d '{"appKey":"stuvgraph","planKey":"pro","name":"Pro","visibility":"PUBLIC"}'
curl -X POST $API/platform/plans/<planId>/versions -H "$H" -H "$J" -d '{"price":{"currency":"USD","amountMinor":4900,"chargeType":"RECURRING","period":"MONTHLY"},"grants":[{"key":"cms.entries.max","intValue":10000}]}'
# publicar con OTRO usuario admin (cuatro ojos):  POST .../versions/<v>/publish {"expectedVersion":0}
curl -X POST $API/platform/organizations/<orgId>/subscriptions -H "$H" -H "$J" -d '{"planVersionId":"<v>","trialDays":14}'
curl "$API/organizations/<orgId>/entitlements?appKey=stuvgraph" -H "$H"
```
(Los valores de `chargeType`/`period`/`visibility` salen del esquema OpenAPI.)

### 4. Pruebas de aislamiento sugeridas
Token de tenant A pidiendo el plan privado de B → 404 idéntico al de id inexistente; token sin rol de plataforma a `/platform/**` → 403; ingesta con `appKey` distinto al del token → evento rechazado.


## Operaciones de plataforma (V10–V14)
Detalle, reglas y scopes en [PLATFORM_OPERATIONS.md](PLATFORM_OPERATIONS.md). Resumen de rutas:

| Ruta | Método | Scope |
|---|---|---|
| `/api/v1/platform/approvals` (+`/{id}`, `/approve`, `/reject`, `/cancel`) | POST/GET | `approvals:request` · `approvals:read` · `approvals:decide` |
| `/api/v1/platform/impersonations` (+`/{id}`, `/{id}/end`) | POST/GET | `impersonation:start` · `impersonation:read` · (`end`: start o revoke) |
| `/api/v1/impersonations/validate` | POST | `impersonation:validate` (servicio) |
| `/api/v1/platform/incidents` (+`/{id}`, `/assign`, `/transition`, `/comments`) | POST/GET | `incidents:write` · `incidents:read` |
| `/api/v1/incidents/alerts` (webhook Alertmanager) | POST | `incidents:ingest` (servicio) |
| `/api/v1/me/devices` (+`/{id}`) | POST/GET/DELETE | `devices:manage` |
| `/api/v1/integrations` (+`/{key}/installs`, `/installs`, `/installs/{id}/disable`, `/installs/{id}/config`) | GET/POST/PUT | `integrations:read:tenant` · `integrations:install:tenant` |
| `/api/v1/platform/integrations` (+`/{key}/retire`), `/api/v1/platform/integration-installs` (+`/{id}/confirm-payment`, `/reject`, `/disable`) | POST/GET | `integrations:write` · `integrations:read` · `billing:write` |
| `/api/v1/organizations/{id}/invoices/{invoiceId}/checkout` | POST | `invoices:pay` (tenant) → `{paymentId, provider, checkoutUrl}` |
| `/api/v1/payments/webhooks/stripe` · `/api/v1/payments/webhooks/nuvei` | POST · POST | público; autenticado por firma/checksum (ver [PAYMENTS.md](PAYMENTS.md)) |
| `/api/v1/platform/payments` (GET) · `/{id}` · `/{id}/refunds` | GET | `payments:read` |
| `/api/v1/platform/payments/{id}/refunds` · `/refunds/{refundId}/confirm-manual` · `/reconcile` | POST | `payments:refund` (+ aprobación `payment.refund` al crear) |

Cambio: `InstallResponse` incluye `checkoutUrl` (enlace de pago mientras `status=PENDING_PAYMENT` con pasarela activada).

También: `GET /api/v1/integrations/events` (scope de servicio `integrations:events:read`, solo eventos de la `app_key` del token) para lectura incremental del ciclo de vida de integraciones.

Errores nuevos: `403` para `ForbiddenOperationException` (p. ej. el solicitante intenta aprobar su propia solicitud).


## Cuentas de servicio y OAuth (2026-11-26)
| Método | Ruta | Acceso |
|---|---|---|
| POST | `/api/v1/oauth/token` | Público (client_credentials; 30/min por IP) |
| POST | `/api/v1/service/organization-tokens` | `organization-tokens:issue` (cuenta de servicio) |
| GET/POST | `/api/v1/platform/service-accounts` | `users:security` |
| POST | `/api/v1/platform/service-accounts/{clientId}/rotate`, `/disable`, `/enable` | `users:security` |
Detalle en `SERVICE_ACCOUNTS.md`.

### GET /api/v1/platform/metrics/summary?period=YYYY-MM
Aggregates for the admin dashboard. Response: `{period, generatedAt, organizations?, subscriptions?, invoices?, payments?, usage?}`. `organizations`/`subscriptions`: `[{key,count}]` by status. `invoices`/`payments`: `[{status,currency,count,totalMinor}]` (payments by `created_at` in the period). `usage`: `[{appKey,metric,quantity,eventCount}]`. Sections are omitted when the token lacks the scope (see ADR-007). 422 on a malformed `period`.

### GET /api/v1/platform/observability/overview?period=24h|7d|30d
Requires `platform:operate`. What needs a person now (`attention`, any date), payments and e-invoices in the period, and API usage: errors, p50/p95, series, top routes and callers. "Delayed" means still unprocessed after one hour.

### GET /api/v1/platform/observability/requests?period=&status=&before=&limit=
Request log, newest first; `status` is a code or a class such as `5xx`, and `nextBefore` is the cursor. Metadata only: route pattern, never the path, body, IP or person. Public routes are logged only when they fail with 5xx. Every response carries `X-Request-Id`. Retention: `OBSERVABILITY_RETENTION` (ISO-8601, default `P60D`).
