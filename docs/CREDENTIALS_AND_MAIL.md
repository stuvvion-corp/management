# Credenciales de integraciones y correo saliente

## Correo desacoplado del proveedor (módulo `mail`)

- `mail.api.MailSender` es la única entrada para enviar correo. adminauth y tenantauth solo arman el contenido.
- Cada proveedor implementa `mail.application.port.output.EmailProvider` (`id`, `settings`, `isConfigured`, `send`).
  Hoy hay tres: `resend` (API HTTP `POST https://api.resend.com/emails`, con WebClient no bloqueante), `smtp` y `disabled`.
- **Añadir un proveedor (p. ej. SES):** crea `mail/adapter/output/ses/SesEmailProvider.kt` y regístralo como `@Bean @Order(n)` en
  `config/MailWiringConfig.kt`. Sus `settings` aparecen solos en Manager > Credenciales y `mail.provider` acepta su `id`. No cambia nada más.
- El proveedor se elige **en cada envío** con `mail.provider`. Si no tiene valor, se usa el primero configurado según el orden:
  Resend (si hay API key) y luego SMTP (si hay host). Sin ninguno configurado, `disabled` solo registra un aviso.
- `POST /api/v1/platform/mail/test {"to": "..."}` envía un correo de prueba con el proveedor activo y queda auditado (`mail.test`).

## Área de credenciales (módulo `credentials`)

| Endpoint | Scope | Uso |
|---|---|---|
| `GET /api/v1/platform/credentials` | `credentials:read` (platform-admin, superadmin) | Estado enmascarado y origen (`DATABASE`, `ENVIRONMENT` o `UNSET`) |
| `GET /api/v1/platform/credentials/changes?key=&cursor=&limit=` | `credentials:read` | Historial inmutable: quién, qué, cuándo y por qué |
| `PUT /api/v1/platform/credentials/{key}` `{value, reason, expectedVersion}` | `credentials:write` (solo superadmin) | Guardar o rotar un valor |
| `POST /api/v1/platform/credentials/{key}/clear` `{reason, expectedVersion}` | `credentials:write` | Borrar el valor guardado para que vuelva a aplicarse el `.env` |

- **Resolución:** primero el valor guardado desde Manager y, si no hay, el valor de arranque del `.env`. Hay una caché de 30 s
  (`CREDENTIALS_CACHE_SECONDS`), así que un cambio llega a todas las instancias sin reiniciar.
- **Cifrado:** AES-256-GCM con IV aleatorio. La clave de la credencial va como dato asociado, así que no se pueden intercambiar filas.
  La clave de datos se deriva por HMAC de `CREDENTIALS_ENCRYPTION_KEY`, que no se guarda nunca en la base de datos. Si esa variable
  falta, se deriva de `ADMIN_MFA_ENCRYPTION_KEY` (con otra clave derivada) y se registra un aviso.
- **Rotación de la clave maestra:** pon la clave nueva en `CREDENTIALS_ENCRYPTION_KEY` con un `CREDENTIALS_ENCRYPTION_KEY_ID` nuevo,
  y la anterior en `CREDENTIALS_PREVIOUS_ENCRYPTION_KEY` / `_ID`. Después vuelve a guardar cada secreto desde Manager y quita la anterior.
- **Nunca se devuelve un secreto:** la API solo muestra `••••••••` más los últimos 4 caracteres, y solo si el valor tiene 16 o más.
  El historial no guarda valores secretos.
- **Inmutabilidad:** `credentials.credential_change` solo tiene `INSERT` y `SELECT` para `management_app`, y un trigger rechaza
  `UPDATE`, `DELETE` y `TRUNCATE` incluso al propietario. Cada cambio también se escribe en `audit.audit_event`
  (`credentials.set` / `credentials.clear`).
- **Concurrencia:** `expectedVersion` evita sobrescribir el cambio de otro administrador (devuelve 409).
- Las cuentas de servicio no pueden recibir scopes `credentials:*`: esta área es solo para personas.
- **KMS (opcional, futuro):** se puede implementar `CredentialCipher` con AWS KMS sin tocar nada más. Requiere crear una clave KMS
  en Terraform y conceder `kms:Encrypt`/`kms:Decrypt` al rol de la instancia, y ambos cambios necesitan autorización.
