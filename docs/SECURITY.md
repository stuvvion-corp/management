> **Nota 2026-11-26 (ADR-006):** ya no existe Keycloak ni ningún otro proveedor de identidad externo; lo que este documento diga sobre él es histórico. Las cuentas de servicio las emite Management (`SERVICE_ACCOUNTS.md`).

# Seguridad

## Autenticación y autorización
- Management emite y valida sus JWT: **firma (JWKS propio), issuer y audiencia (`stuvvion-management`)**. Sin token válido → 401; sin permiso → 403; lo no declarado en `SecurityConfig` → denegado (`denyAll`).
- **Usuarios de plataforma (Owner/Swagger)**: sus permisos salen del **rol de realm**, mapeados en el servidor por `PlatformRoleScopes`; no pueden "pedirse" scopes.
| Rol | Alcance |
|---|---|
| platform-support | solo lectura (organizaciones, apps, planes, suscripciones, entitlements, consumo, facturas, auditoría) |
| platform-billing | lo anterior (sin auditoría) + tarifas, corridas y estados de facturas |
| platform-admin | todo, incluida escritura de organizaciones/planes/suscripciones, **publicar planes** y `platform:operate` |
- **Cuentas de servicio** (CMS, Ecommerce…): `client_credentials`, scope `usage:write`; `app_key` y `actor_type=SERVICE` los fija Management (el cliente no los controla) y la API rechaza eventos de otra aplicación.
- **Planes privados Enterprise**: visibilidad filtrada en SQL; un tenant ajeno recibe el mismo 404 que para un id inexistente (sin enumeración).
- Principio de cuatro ojos: publicar una versión exige un aprobador distinto del creador/modificador (`management.plans.require-distinct-approver`).
- Concurrencia optimista (`expectedVersion`) en todas las mutaciones; idempotencia en consumo y facturación.

## Protecciones
Rate limit por principal (429 + `Retry-After`) · CORS solo con orígenes explícitos (`CORS_ALLOWED_ORIGINS`) · CSRF no aplica (Bearer, sin cookies) · validación Bean Validation en todos los Request · SQL parametrizado · respuestas de error sin trazas · tamaño de cuerpo ≤ 256 KB (API) / 1 MB (borde) · cabeceras HSTS/nosniff en Caddy · `/actuator/*` no público (solo `health`).

## Secretos
Solo por entorno (`.env` fuera de git, o gestor de secretos). Generar con `openssl rand -base64 32`. Rotación: cambiar el valor, recrear el servicio; para cuentas de servicio, rotar el secretoo en la consola y actualizar la aplicación cliente. Nunca se registran tokens/contraseñas.

## Contenedor
Usuario no root, FS de solo lectura, `cap_drop ALL`, `no-new-privileges`, redes internas.

## Datos personales (LOPDP)
Management guarda nombre de organización y `sub` del actor en auditoría (seudónimo). No guarda credenciales ni biometría. Pendientes formales (no acreditados por código): registro de tratamientos, política de retención de auditoría, contratos con encargados, procedimiento de derechos de titulares y de brechas.

## Notas / riesgos abiertos
- El cliente `stuvvion-cms` del realm usa `app_key=cms`, que **no existe en el catálogo** (la app se llama `stuvgraph`): sus eventos serán rechazados; eliminar el cliente o añadir la app al catálogo.
- Postgres/Redis en una sola máquina: sin alta disponibilidad.
- Impersonación, aprobaciones, incidentes, notificaciones push e integraciones aún no implementadas (ver README).
