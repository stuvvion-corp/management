# Cuentas de servicio (apps de primera parte)

Identidades máquina-a-máquina de StuvGraph, StuvCommerce, Alertmanager, etc. Las emite y valida Management (`serviceauth`); no hay proveedor externo.

## Obtener un token (RFC 6749 §4.4)
```
POST /api/v1/oauth/token
Content-Type: application/x-www-form-urlencoded

grant_type=client_credentials&client_id=stuvvion-stuvgraph&client_secret=sas_...   (o HTTP Basic)
[&scope=entitlements:read usage:write]   # opcional: solo puede reducir los scopes de la cuenta
```
Respuesta `200`: `{ "access_token", "token_type":"Bearer", "expires_in":300, "scope":"..." }` con `Cache-Control: no-store`.
Cualquier fallo de credenciales devuelve el mismo `401 {"error":"invalid_client"}`; grant distinto → `400 unsupported_grant_type`.
Límites: 30 solicitudes/min por IP en este endpoint + bloqueo por cuenta (10 fallos → 15 min, configurable `management.serviceauth.*`).

## Administración (scope `users:security`, platform-admin)
| Método | Ruta | Efecto |
|---|---|---|
| GET | `/api/v1/platform/service-accounts` | Lista (sin secretos) |
| POST | `/api/v1/platform/service-accounts` | Crea `{clientId, description, scopes[], appKey?}`; devuelve el **secreto una sola vez** |
| POST | `/{clientId}/rotate` `{graceSeconds}` | Nuevo secreto; el anterior sigue válido `graceSeconds` (0 = revocar ya; máx. 7 días) |
| POST | `/{clientId}/disable` · `/enable` | Activa/desactiva |
Todas las operaciones quedan en auditoría (sin secretos). Esquema: `serviceauth.service_account` (V25).

## Alta inicial en producción
1. Iniciar sesión como `platform-admin` (bootstrap).
2. Crear `stuvvion-stuvgraph` (scopes `tenant:sso:validate entitlements:read usage:write`, `appKey=stuvgraph`), `stuvvion-stuvcommerce` (idem, `appKey=stuvcommerce`) y `stuvvion-alertmanager` (`incidents:ingest`).
3. Guardar cada secreto en el gestor de secretos de la app (`MANAGEMENT_CLIENT_SECRET`) y fijar `MANAGEMENT_TOKEN_URL=<management>/api/v1/oauth/token`.
4. Rotar cada 90 días con `graceSeconds=3600`.
Desarrollo: `ops/seed/dev-seed.sql` crea las tres cuentas con el secreto de desarrollo documentado en el propio seed (nunca usarlo fuera de local).
