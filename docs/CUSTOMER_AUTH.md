> **Nota 2026-11-26 (ADR-006):** ya no existe Keycloak ni ningún otro proveedor de identidad externo; lo que este documento diga sobre él es histórico. Las cuentas de servicio las emite Management (`SERVICE_ACCOUNTS.md`).

# Autenticación de clientes y acceso a las apps (`/api/v1/tenant/*`)

Management es la **única autoridad de identidad, plan, cuota y pago** del ecosistema. Los clientes (quienes contratan StuvGraph, StuvCommerce…)
se registran aquí; **ni el CMS ni el e-commerce tienen login, registro, planes ni cobro de suscripción propios**. Las apps y las cuentas de servicio
también se autentican contra Management (`/api/v1/oauth/token`).

| Quién | Cómo se autentica | Token (`iss`) |
|---|---|---|
| Administrador STUVVION | `/api/v1/auth/*` (+ TOTP) | `stuvvion-management-admin` |
| **Cliente (tenant)** | `/api/v1/tenant/auth/*` | `stuvvion-management-tenant` |
| App / servicio | `POST /api/v1/oauth/token` (`client_credentials`) | `serviceauth` |

Los tres se validan con el mismo `SecurityConfig` (decodificador por emisor). El token de cliente lleva `org_id`, `sid`, `actor_type=TENANT_USER`
y solo scopes `tenant:*` más los de lectura propia (`plans:read:tenant`, `entitlements:read`, `usage:read`, `invoices:read`; el dueño además `invoices:pay`).
**Nunca** lleva scopes de plataforma. Con el correo sin verificar solo tiene `tenant:profile`.

## Endpoints

Públicos (rate limit por IP; respuestas genéricas): `POST /tenant/auth/register` (202, igual exista o no el correo), `verify-email`, `resend-verification`,
`login`, `refresh` (rotación con detección de reutilización), `forgot-password`, `reset-password` (también acepta el token de invitación).

Autenticados: `POST /tenant/auth/logout`, `GET /tenant/me`, `PUT /tenant/me/password`, `GET|POST /tenant/members` (solo OWNER verificado),
`GET /tenant/apps`, `POST /tenant/apps/{appKey}/subscribe {planVersionId}`, `POST /tenant/apps/{appKey}/change-plan {planVersionId, immediately=false}` (solo propietario con correo verificado; `immediately=false` programa el cambio para el final del período y la suscripción devuelve `pendingPlanVersionId`; sin suscripción viva → 404), `POST /tenant/apps/{appKey}/launch` (cuerpo opcional `{state}`: lo genera la app al iniciar el login y vuelve en la URL, anti login-CSRF).
Cuotas, planes y facturas: los endpoints existentes `/entitlements`, `/usage`, `/plans`, `/invoices` con el mismo token (el panel del cliente los consume).

## Una app = una suscripción = un acceso

Cada app se contrata y se abre por separado (`entitlements.subscription` es única por `organización + app_key`). Abrir una app:

1. El cliente llama `POST /tenant/apps/{appKey}/launch` (cuerpo opcional `{state}`: lo genera la app al iniciar el login y vuelve en la URL, anti login-CSRF).→ `{launchUrl: "<URL de la app>?code=<un solo uso, 60 s>"}`. Exige correo verificado y suscripción `TRIAL|ACTIVE` **de esa app**.
2. La app (CMS/Commerce) recibe `?code=`, y con su **cuenta de servicio** (scope `tenant:sso:validate`, claim `app_key`) llama `POST /tenant/sso/validate {code}`.
3. Management devuelve la identidad (usuario, organización, rol, estado/plan de la suscripción **a esa app**). El código solo sirve para la app para la que se emitió.
4. La app crea/actualiza localmente su espacio (JIT) y abre sesión local. La sesión local NO es una credencial: no hay contraseña en la app.

## Verificación de tokens por terceros (JWKS)

`GET /.well-known/jwks.json` (público, sin autenticación) publica **solo la clave pública RS256** con la que se firman los tokens de cliente (`kid`, `n`, `e`; nunca material privado).
Una app (p. ej. StuvCommerce) valida el access token **sin compartir secretos** verificando firma con este JWKS, `iss = stuvvion-management-tenant`, caducidad y los claims `org_id` y `role`.
Los tokens de administrador (`stuvvion-management-admin`) y los de servicio tienen otro `iss`, así que esa validación los rechaza. Rotar la clave cambia el `kid`.

## Configuración

`TENANT_JWT_ISSUER`, `TENANT_ACCESS_TTL_SECONDS`, `TENANT_REFRESH_TTL_DAYS`, `TENANT_MAX_FAILED_ATTEMPTS`, `TENANT_LOCK_MINUTES`, `TENANT_SELF_SERVICE_TRIAL_DAYS`,
`CUSTOMER_PORTAL_URL` (enlaces de los correos), `TENANT_MAIL_FROM`, `TENANT_LAUNCH_STUVGRAPH_URL`, `TENANT_LAUNCH_STUVCOMMERCE_URL`, `TENANT_LAUNCH_STUVFACT_URL`, `TENANT_LAUNCH_STUVERP_URL` (p. ej. `https://e-invoice.tu-dominio.com/`). Sin URL, la app no muestra «Open».
Comparte `ADMIN_JWT_PRIVATE_KEY` y SMTP con la autenticación de administradores. Las cuentas de servicio de cada app necesitan los scopes `tenant:sso:validate` y `entitlements:read` (la app consulta SOLO las cuotas de su propio `app_key`).

## Seed (desarrollo / primera puesta en marcha)

```bash
DATABASE_URL=postgresql://user:pass@host:5432/management \
SEED_OWNER_EMAIL=owner@tu-empresa.com SEED_OWNER_PASSWORD='una-clave-de-12+-caracteres' \
ops/seed/seed-dev.sh
```
Siembra (idempotente) los planes publicados de StuvGraph y StuvCommerce, la organización `demo`, su usuario OWNER **ya verificado** y suscripciones ACTIVAS a StuvGraph (plan free) y a StuvCommerce (plan starter).
Luego: `POST /api/v1/tenant/auth/login` → `POST /api/v1/tenant/apps/stuvgraph/launch` → abrir `launchUrl` en el CMS. La contraseña se hashea con bcrypt al vuelo y no se guarda.
Los precios son valores iniciales derivados del `PlanSeeder` del CMS (StuvCommerce = precio del bundle − precio del CMS) y son editables con el flujo normal de planes (nueva versión + aprobación). Enterprise ("contactar ventas") no se siembra.

## Estado de validación
Escrito. **No compilado ni ejecutado** (sin acceso a Maven/Gradle en la sesión de desarrollo). Verificado: migraciones V22/V23 y el seed contra PostgreSQL 16. Pendiente: `./gradlew test` (incluye `TenantAuthFlowTest`, `TenantScopesAndPolicyTest` y las pruebas de arquitectura).
