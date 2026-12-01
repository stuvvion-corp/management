# ADR-006 — Un único servicio de identidad: el de Management (sin Keycloak)

**Estado:** aprobado por el propietario (2026-11-26). Supersede a ADR-003.

## Contexto
Coexistían dos servicios de identidad: el login propio de Management (`adminauth`, `tenantauth`) y Keycloak (frontend KMP, apps y cuentas de servicio). Regla no negociable del propietario: **un solo servicio, interno, sin marca de terceros visible**.

## Opciones evaluadas
| | A. Login propio de Management (elegida) | B. Keycloak para todas las personas |
|---|---|---|
| Marca/UX | 100 % propia: pantallas del producto (Compose y React), correos propios | Requiere tema Keycloak (FreeMarker/CSS), el flujo redirige a otro dominio (`auth.*`); la personalización total (pantallas, correos, errores) exige mantener un tema paralelo |
| Servicios a operar | 0 adicionales | +1 (Keycloak + su BD, JVM, parches, HA) |
| Superficie de ataque | La que ya existe y está probada (BCrypt, TOTP, rotación de refresh con detección de reutilización, bloqueo por cuenta, sesiones revocables, auditoría) | Más superficie (consola admin, realm, extensiones) y migración de usuarios |
| Migración | Ninguna para personas; se retira un componente | Importar hashes/usuarios, MFA, sesiones; plan de reversión |
| Riesgo | Mantenemos nosotros OAuth de cuentas de servicio (pequeño: `client_credentials`) | Menor código propio, mayor dependencia |

## Decisión
1. **Personas** (administradores de plataforma y clientes): login propio de Management. Sin OIDC/PKCE hacia un IdP externo; el frontend KMP (3 plataformas) usa `/api/v1/auth/*` y `/api/v1/tenant/auth/*`.
2. **Cuentas de servicio de las apps** (StuvGraph, StuvCommerce, Alertmanager…): **emisor propio dentro de Management** — `POST /api/v1/oauth/token` (`client_credentials`), módulo `serviceauth`, tokens RS256 de 5 min con `iss` propio y la misma clave que el resto de los tokens de Management (publicada en `/.well-known/jwks.json`). Las apps ya usaban exactamente ese contrato (form `grant_type/client_id/client_secret`), por lo que solo cambia `MANAGEMENT_TOKEN_URL`.
3. Keycloak se elimina del código, compose, Caddy, Prometheus y `.env`. No queda ningún decodificador de terceros: un token de otro emisor se rechaza.
4. La guardia de impersonación deja de consultar Keycloak: **todo administrador de plataforma está protegido** (consulta al directorio `adminauth`, fail-closed).

## Consecuencias
- Tokens de cuentas de servicio no se revocan por request (TTL 300 s): deshabilitar una cuenta surte efecto en ≤ 5 min. Aceptado; para corte inmediato, rotar con gracia 0 (invalida el secreto) y reducir TTL.
- Los secretos se guardan como SHA-256 de un valor aleatorio de 256 bits (no BCrypt: no hay contraseña humana que proteger y evita coste de CPU en el camino caliente).
- Cambio incompatible: las apps deben apuntar `MANAGEMENT_TOKEN_URL` a `<management>/api/v1/oauth/token` y usar secretos emitidos por Management. Configuración retirada: `OIDC_ISSUER_URI`, `OIDC_JWK_SET_URI`, `KEYCLOAK_*`, `IMPERSONATION_GUARD`. Renombrada: `OIDC_AUDIENCE` → `JWT_AUDIENCE`.
- Plan de reversión: el código de Keycloak está en el historial de git (commit previo a esta rama); revertir esta rama restaura el decodificador dual y los compose. No hay migración de datos que deshacer salvo `DROP SCHEMA serviceauth` (V25).

## Referencias
`SERVICE_ACCOUNTS.md`, `AUTHENTICATION.md`, `CUSTOMER_AUTH.md`.
