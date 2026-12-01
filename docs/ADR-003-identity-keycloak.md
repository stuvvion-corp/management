# ADR-003 — Identidad: Keycloak como IdP; Management como resource server

**Estado:** SUPERSEDIDO por ADR-006 (2026-11-26). Se conserva solo como historia.
**Fecha original:** 2026-11.

**Contexto.** Spring Authorization Server solo soporta servlet; Management es WebFlux. Implementar OAuth/OIDC propio queda descartado.

**Decisión.** Keycloak (realm `stuvvion`) emite los tokens; Management valida JWT (issuer + audiencia `stuvvion-management`) y no guarda credenciales.
- Owner: cliente público, Authorization Code + PKCE S256, redirect `org.stuvvion.owner://callback`. OTP obligatorio (`CONFIGURE_TOTP`).
- CMS/Ecommerce: cuentas de servicio (client_credentials), scope `usage:write`, claims `app_key` y `actor_type=SERVICE` fijados por mapper (el cliente no los controla).
- Roles de plataforma (`platform-admin|billing|support`) → scopes mediante `PlatformRoleScopes` (dominio compartido, mapa autoritativo en el servidor; ver docs/SECURITY.md). Los clientes de Owner/Swagger no piden scopes de plataforma: los otorga el rol.

**Consecuencias.** El backend sigue siendo la autoridad de permisos; la biometría local no sustituye al servidor. Pendiente `[VERIFICAR]`: `org_id` para usuarios de tenant, rotación de secretos, HA de Keycloak, sesión/revocación.
