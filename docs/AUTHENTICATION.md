> **2026-11-26 — ADR-006:** Keycloak se eliminó por completo. Personas (administradores y clientes) y cuentas de servicio de las apps se autentican únicamente con Management; ver `ADR-006-single-identity-service.md` y `SERVICE_ACCOUNTS.md`. Las menciones a Keycloak más abajo son históricas.

# Autenticación de administradores (código propio, equivalente a Laravel Fortify)

**Decisión:** el acceso de los administradores a STUVVION Management lo resuelve **Management mismo** (código propio y mantenible, contexto `adminauth`).
No existe ningún otro proveedor de identidad: las apps (CMS, Ecommerce…) usan cuentas de servicio emitidas aquí.

## Equivalencias con Fortify
| Fortify | Management (`/api/v1/...`) |
|---|---|
| login | `POST /auth/login` → `AUTHENTICATED` (tokens) o `MFA_REQUIRED` (+ `challengeToken`) |
| two-factor challenge (TOTP / recovery code) | `POST /auth/two-factor-challenge` `{challengeToken, code}` o `{challengeToken, recoveryCode}` |
| logout | `POST /auth/logout` (revoca la sesión al instante) |
| forgot / reset password | `POST /auth/forgot-password` (siempre 202), `POST /auth/reset-password` `{token,newPassword}` |
| update password | `POST /me/account/password` (pide la actual; cierra las demás sesiones) |
| password.confirm | las acciones sensibles piden `password` en el cuerpo y cuentan como intento fallido |
| enable / confirm / disable 2FA | `POST /me/account/two-factor` → secreto + `otpauthUri` (QR); `.../confirm {code}` → 8 códigos de recuperación (se ven una sola vez); `.../disable` |
| regenerar recovery codes | `POST /me/account/two-factor/recovery-codes` |
| sesiones del navegador | `GET/DELETE /me/account/sessions`, `POST /me/account/logout-others` |
| (extra) renovar sesión | `POST /auth/refresh` (rotación; reutilizar un refresh viejo revoca la sesión) |
| (extra) alta de admins | `POST /platform/admins` → invitación por correo (enlace de un solo uso, 72 h) |

## Seguridad (hechos del código)
- Contraseñas: bcrypt (coste 12), política ≥12 caracteres y no trivial. Cuenta inexistente y contraseña errónea responden **igual** (y tardan igual).
- Bloqueo por cuenta tras 5 fallos (15 min; configurable). Los intentos de 2FA y de confirmación de contraseña también cuentan.
- TOTP RFC 6238 (SHA-1, 6 dígitos, 30 s, ±1 ventana) con **anti-replay**. Secreto cifrado AES-256-GCM (clave en el entorno, no en la BD).
- Tokens: access RS256 de 15 min con `sid`; en cada petición se comprueba que la sesión siga activa (logout/revocación inmediatos). Refresh opaco, solo se guarda su SHA-256, rotación y detección de reutilización.
- Reset/invitación: token aleatorio de un solo uso, solo se guarda el hash; al restablecer se cierran todas las sesiones.
- Auditoría de login, fallos (motivo interno; al cliente no), MFA, cambios de contraseña, sesiones y gestión de admins. Nunca se registran contraseñas, tokens ni códigos; el correo solo como hash corto.
- No se puede deshabilitar/degradar al último `platform-admin` ni a uno mismo. El reinicio de MFA de otro admin exige **aprobación de otra persona** (acción `admin.mfa.reset`).
- Los roles (`platform-admin|billing|support`) viajan en el token y se traducen a scopes con la misma tabla de siempre.

## Puesta en marcha
1. `ADMIN_JWT_PRIVATE_KEY` (RSA PKCS8 base64 en una línea), `ADMIN_MFA_ENCRYPTION_KEY` (`openssl rand -base64 32`), `ADMIN_APP_URL` (obligatorias en producción; ver `.env.example`).
2. Primer arranque: `BOOTSTRAP_ADMIN_EMAIL` + `BOOTSTRAP_ADMIN_PASSWORD` crean un `platform-admin` solo si no hay ninguno. Entre, **active el 2FA** y borre esas variables.
3. SMTP (`SMTP_HOST`…): sin él no salen los correos de reset/invitación (el sistema lo avisa en el log, sin imprimir el token).

## Pendiente / límites
- **No compilado ni ejecutado** contra Gradle/Postgres reales; el primer `./gradlew build` es la validación. `spring-boot-starter-mail` marcado `[VERIFICAR]`.
- No hay límite de intentos **por IP**: ponerlo en el proxy (Caddy/Nginx) para `/api/v1/auth/*`. El bloqueo por cuenta existe en el código.
- MFA obligatorio para todos: hoy es opcional por usuario; si se quiere forzarlo, añadir la condición en el login (cambio pequeño).
- WebAuthn/passkeys no incluido (TOTP + códigos de recuperación sí). Se puede añadir como segundo método.
