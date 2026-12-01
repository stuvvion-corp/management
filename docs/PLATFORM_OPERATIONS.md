> **Nota 2026-11-26 (ADR-006):** ya no existe Keycloak ni ningún otro proveedor de identidad externo; lo que este documento diga sobre él es histórico. Las cuentas de servicio las emite Management (`SERVICE_ACCOUNTS.md`).

# Operaciones de plataforma (aprobaciones, impersonación, incidentes, push, integraciones)

> Estado: **código escrito, sin compilar ni ejecutar** (sin Gradle/Docker en el entorno de generación). Validación real: `./gradlew build integrationTest`. Todo lo marcado `[VERIFICAR]` depende de eso o de un servicio externo.

## 1. Mapa

| Contexto | Esquema (migración) | Responsabilidad | Expone a otros contextos (`api`) |
|---|---|---|---|
| `approvals` | `approvals` (V10) | Cuatro ojos para operaciones sensibles | `ApprovalApi.consume` |
| `impersonation` | `impersonation` (V11) | Acceso temporal como usuario de un tenant | — |
| `incidents` | `incidents` (V12) | Incidentes, línea de tiempo, webhook de alertas | — |
| `notifications` | `notifications` (V13) | Dispositivos y push (outbox) | `PushNotifier.notifyAlert` |
| `integrations` | `integrations` (V14) | Catálogo, elegibilidad, instalación/activación | — |

Dependencias entre contextos solo por `..api..` (ArchUnit): `impersonation → approvals, organizations`; `incidents → notifications, organizations`; `integrations → entitlements, organizations`.

## 2. Scopes nuevos (roles → `PlatformRoleScopes`)

| Scope | support | billing | admin |
|---|:-:|:-:|:-:|
| `approvals:read` · `impersonation:read` · `incidents:read` · `integrations:read` · `devices:manage` | ✔ | ✔* | ✔ |
| `approvals:request` | | ✔ | ✔ |
| `approvals:decide` · `impersonation:start` · `impersonation:revoke` · `incidents:write` · `integrations:write` | | | ✔ |

\* billing no recibe `impersonation:read`. Scopes de **servicio** (cliente OAuth, no rol): `incidents:ingest` (cliente `stuvvion-alertmanager`), `impersonation:validate` e `integrations:events:read` (clientes de las apps). Scopes de **tenant**: `integrations:read:tenant`, `integrations:install:tenant` (token con claims `org_id` y `app_key`, mismo contrato que `plans:read:tenant`) `[VERIFICAR]` cómo Keycloak emite ese token de tenant.

## 3. Aprobaciones (cuatro ojos)
- `POST /api/v1/platform/approvals` `{action, targetType, targetId, organizationId?, reason(10-500), ttlMinutes?(1-1440, def. 60)}`.
- `POST …/{id}/approve|reject` `{note?, expectedVersion}`; `POST …/{id}/cancel`; `GET` lista (keyset) y detalle.
- Reglas (dominio **y** CHECK en BD): el aprobador ≠ solicitante; solo `PENDING` y no vencida; `APPROVED` se **consume una vez** y solo para la misma (acción, tipo, objetivo, solicitante). Un job marca `EXPIRED` cada minuto.
- Uso desde otro contexto: dentro de la transacción de la operación, `approvals.consume(id, "plan.publish", "plan", planId, actor.id)`. Respuesta uniforme `409` si no vale (no revela por qué).
- Lo exige la impersonación (`IMPERSONATION_REQUIRE_APPROVAL`, `true` por defecto en el compose de producción). La **publicación de planes ya tiene su propio cuatro-ojos** (`requireDistinctApprover` en `PlanService`): no se duplica. Otras operaciones sensibles futuras deben llamar a `ApprovalApi.consume`.
- Con dos administradores mínimo (uno solicita, otro aprueba).

## 4. Impersonación
- `POST /api/v1/platform/impersonations` `{targetUserId, organizationId, appKey, reason(10-500), durationMinutes?(1-30, def. 15), approvalId?}` → `201` con `grantToken` **una sola vez** (`Cache-Control: no-store`). En BD solo SHA-256.
- Reglas: no a uno mismo ni a `management.impersonation.protected-subjects` (denegación **auditada**); organización activa; **una sesión activa por administrador** (índice único parcial); máx. 30 min (CHECK en BD).
- `POST …/{id}/end` (dueño, o `impersonation:revoke` → estado `REVOKED`; ajeno sin permiso → 404). `GET` lista/detalle con filtro por organización.
- **La aplicación** del tenant llama `POST /api/v1/impersonations/validate {token}` con su token de servicio (`impersonation:validate`); la app validada sale del token (`app_key`), no del cuerpo → una app no valida sesiones de otra. Respuesta: `realActorId`, `effectiveUserId`, `organizationId`, `expiresAt`, `impersonated=true`, **`platformOperationsAllowed=false`**.
- Una sesión suplantada **no puede** operar Management: el grant no es un JWT de Management; solo sirve en la app destino.
- La app debe: mostrar un indicador inequívoco, registrar `realActorId` + `effectiveUserId` + `sessionId` en cada acción, cachear la validación ≤ 60 s y cerrar al expirar.
- Auditoría: `impersonation.start` / `impersonation.end`. Las validaciones no se auditan en Management (volumen); las acciones las audita cada app. `[VERIFICAR]` que las apps lo implementen.
- **Protección de administradores:** siempre activa y combinada: la lista `IMPERSONATION_PROTECTED_SUBJECTS` **+** cualquier sujeto que exista en el directorio de administradores (`adminauth`). No se puede impersonar a un administrador de plataforma.

## 5. Incidentes
- Estados: `OPEN → ACK → INVESTIGATING → MITIGATED → RESOLVED → CLOSED` (reabrir = `RESOLVED → INVESTIGATING`; `CLOSED` es final). Severidad `SEV1..SEV4`; **SEV1/SEV2 envían push**.
- API: `POST/GET /api/v1/platform/incidents`, `GET …/{id}` (incidente + línea de tiempo), `POST …/{id}/assign {assignee, expectedVersion}`, `…/transition {status, note?, expectedVersion}`, `…/comments {body}`. Filtros `status`, `assignedTo`; keyset.
- Línea de tiempo **solo-inserción** (trigger + permisos). Cada cambio se audita en la misma transacción.
- **Alertmanager:** `POST /api/v1/incidents/alerts` (scope `incidents:ingest`). Deduplica por `fingerprint` (índice único parcial entre incidentes abiertos): re-disparo → evento `ALERT_REPEAT`; `resolved` → evento `ALERT_RESOLVED` (no cierra solo: lo decide una persona). Severidad: `critical→SEV1`, `page|high→SEV2`, `warning→SEV3`, `info|low→SEV4`, otro→SEV3. `app` (etiqueta) → `appKey`.
- Alertmanager autentica con OAuth2 client_credentials (cliente `stuvvion-alertmanager`, secreto `STUVVION_ALERTMANAGER_SECRET`); config en `ops/alertmanager/`. `[VERIFICAR]` URL interna del token de Keycloak y que el `iss` coincida con el configurado en Management.

## 6. Push
- Registro: `POST /api/v1/me/devices {platform: IOS|ANDROID|WEB, token, label?, minSeverity?(1-4, def. 2)}`; `GET`; `DELETE /{id}` (solo el dueño). Máx. 10 por usuario. El token no se devuelve (solo sufijo).
- Contenido **genérico fijado en el servidor** ("Hay un evento que requiere atención…" + `type`, `id`, `severity`); nunca nombres, datos de clientes ni secretos.
- Outbox transaccional: el incidente y su notificación se confirman juntos. Despachador cada 5 s con `FOR UPDATE SKIP LOCKED` y arrendamiento de 2 min (varias réplicas sin duplicar), reintentos con backoff 30 s→15 min, 6 intentos → `DEAD`; token inválido → dispositivo deshabilitado. Purga: enviadas 7 d, muertas 30 d.
- Proveedores: `PUSH_PROVIDER=log` (dev, no envía) | `fcm` (HTTP v1; `FCM_SERVICE_ACCOUNT_FILE` montado como secreto de archivo). iOS: FCM→APNs (subir la clave APNs en Firebase). `[VERIFICAR]` contra un proyecto Firebase real: no se pudo ejecutar.
- Limitaciones: iOS no garantiza entrega en segundo plano ni con "no molestar"; las alertas críticas deben tener un segundo canal (correo en Alertmanager, ver `alertmanager.yml`).
- Los tokens de dispositivo están en claro en BD (se necesitan para enviar): cifrado de disco/volumen + rol `management_readonly` **sin** acceso a `notifications`.

## 7. Integraciones
- Catálogo (plataforma): `POST/GET /api/v1/platform/integrations`, `POST …/{key}/retire`. Precios en **unidades menores** + moneda; modelos `FREE | ONE_TIME | RECURRING | USAGE`; `appKeys` = aplicaciones compatibles; `entitlementKey` opcional (la organización debe tener ese entitlement ≥ 1). Semilla: `ecommerce-link` (CMS↔Ecommerce, gratuita) `[VERIFICAR con negocio]`.
- Tenant (token con `org_id` + `app_key`): `GET /api/v1/integrations` (solo las compatibles con SU app, con `eligible/reason/installed` y condiciones), `POST /{key}/installs`, `GET /installs`, `POST /installs/{id}/disable`, `PUT /installs/{id}/config {configRef}`.
- Flujo: catálogo → elegibilidad (compatibilidad, organización activa, entitlement) → **condiciones congeladas** (`terms_snapshot`) → si hay algo que cobrar, `PaymentAuthorizer` → `ACTIVE` solo con autorización. Sin cobro (FREE) → `ACTIVE` directo.
- Pago: **solo existe `ManualPaymentAuthorizer`** (deja `PENDING_PAYMENT`; facturación confirma con `POST /api/v1/platform/integration-installs/{id}/confirm-payment {reference, expectedVersion}`, scope `billing:write`). Un proveedor real implementa el puerto `PaymentAuthorizer`.
- Secretos: **jamás** se guardan; `configRef` es una referencia opaca al secreto del almacén de la app.
- **Eventos de ciclo de vida** (V15): cada activación/desactivación/rechazo se registra (misma transacción, tabla solo-inserción). La app los lee por **pull** con `GET /api/v1/integrations/events?cursor=&limit=` (token de servicio con `integrations:events:read`; solo ve los de su `app_key`) y guarda el `nextCursor`. `DISABLED` → la app revoca tokens/webhooks y cancela tareas; `ACTIVATED` → habilita. Es lectura periódica (30–60 s), no un webhook: más simple y sin secretos entrantes.
- **Facturación:** la cuota de **activación** se cobra por `PaymentAuthorizer` (no se factura de nuevo). La cuota **recurrente** (`RECURRING`) entra como línea `INTEGRATION` en la factura mensual de la suscripción de esa (organización, app) vía `IntegrationChargesApi`: se factura cada periodo en que la instalación estuvo activa desde **antes** del inicio del periodo y no se desactivó dentro de él (sin prorrateo; el mes de activación lo cubre el pago de activación) `[VERIFICAR con negocio]`. Solo en la moneda de la factura (otra moneda se omite). **Consumo (`USAGE`):** la app reporta el consumo a `usage` con la métrica `integration.<integrationKey>.<usageUnit>` (hay que crearla en el catálogo de métricas con esa misma unidad). Al facturar el periodo se cobra `(consumo − unidades incluidas) × precio por unidad` (redondeo hacia arriba a la unidad menor) como línea `INTEGRATION` con la métrica y la cantidad. El consumo cuenta desde la activación (incluido el mes de activación) y también si se desactivó dentro del periodo; no cuenta antes de activar ni después de desactivar. Se reutilizan los totales de `usage`, así que cierra el periodo (`closePeriod`) antes de facturar para evitar eventos tardíos `[VERIFICAR con negocio]`.

## 8. Pruebas incluidas (sin ejecutar)
`platformops/ApprovalDomainTest`, `ImpersonationTest` (servicio con fakes), `IncidentAndIntegrationDomainTest`, `IntegrationBillingTest`, y la de integración `PlatformOpsPostgresIntegrationTest` (Testcontainers: huella única de incidentes, línea de tiempo solo-inserción, `SKIP LOCKED` sin duplicados, umbral de severidad, cuatro-ojos en BD, una impersonación activa por admin, unicidad de instalación viva, eventos por app y consulta de cargos recurrentes). **Todas sin ejecutar.** Faltan pruebas de contrato de los controladores y una de `BillingService` con líneas de integración.
