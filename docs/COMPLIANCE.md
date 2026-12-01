> **Nota 2026-11-26 (ADR-006):** ya no existe Keycloak ni ningún otro proveedor de identidad externo; lo que este documento diga sobre él es histórico. Las cuentas de servicio las emite Management (`SERVICE_ACCOUNTS.md`).

# Cumplimiento — mapeo de controles (LOPDP Ecuador, ISO/IEC 27001/27701)

> **Esto no es una certificación ni una opinión legal.** Es un mapeo de lo que el código/operación ya aporta y de lo que falta. Un cumplimiento real exige evaluación formal, evidencia y responsables. Estados: ✔ implementado en código · ◐ parcial · ✘ falta · ❓ no verificable aquí.

## 1. Mapeo técnico
| Tema | Control | Estado | Dónde / evidencia | Brecha |
|---|---|:-:|---|---|
| Control de acceso (27001 A.5.15, A.8.2) | Mínimo privilegio por rol→scope; denegar por defecto | ✔ | `PlatformRoleScopes`, `SecurityConfig` (anyExchange denyAll) | Revisión periódica de accesos (proceso) ✘ |
| Autenticación fuerte (A.8.5) | Login propio + TOTP | ◐ | `adminauth`/`tenantauth` (política de contraseñas, bloqueo, auditoría) | Exigir MFA a roles `platform-*` (política en `adminauth`) ❓ |
| Registro y auditoría (A.8.15) | Auditoría append-only, misma transacción, particionada | ✔ | `audit.*`, V3/V9, trigger + permisos | Envío a almacenamiento inmutable externo/SIEM ✘ |
| Separación de funciones (A.5.3) | Cuatro ojos | ◐ | `approvals` | Solo cableado a impersonación |
| Acceso privilegiado (A.8.2) | Impersonación con motivo, límite 30 min, auditada | ✔ | `impersonation` | Acciones dentro de la app: responsabilidad de cada app ❓ |
| Gestión de incidentes (A.5.24–A.5.28) | Registro, línea de tiempo inmutable | ✔ | `incidents` | Procedimiento escrito, simulacros ✘ |
| Cifrado en tránsito (A.8.24) | TLS en Caddy | ✔ | `ops/caddy` | TLS interno entre contenedores ✘ |
| Cifrado en reposo | — | ✘ | — | Cifrado de disco/volumen y de backups |
| Gestión de secretos (A.8.24) | Secretos por entorno/archivo; no se guardan secretos de integraciones | ◐ | `.env`, `configRef` | Gestor de secretos y rotación ✘ |
| Backups/continuidad (A.8.13, ISO 22301) | — | ✘ | `docs/OPERATIONS.md` (guía) | Backups probados, RPO/RTO |
| Gestión de vulnerabilidades (A.8.8) | — | ✘ | — | Escaneo de dependencias/imagen en CI |
| Minimización (LOPDP art. 10 / 27701) | Management guarda ids opacos (`sub`), no nombres/emails de usuarios finales | ✔ (diseño) | modelo de datos | Verificar que no se loguee PII ❓ |
| Notificaciones | Push con contenido genérico | ✔ | `NotificationService.notifyAlert` | — |

## 2. Datos personales tratados por Management (inventario inicial)
| Dato | Dónde | Finalidad | Titular | Retención propuesta |
|---|---|---|---|---|
| `sub` (id opaco) del administrador y de usuarios suplantados | `audit.*`, `incidents.*`, `approvals.*`, `impersonation.session` | Trazabilidad / seguridad | Personal, usuarios de tenants | Auditoría 24 meses (ver §3) |
| Token de dispositivo push + etiqueta | `notifications.device` | Alertas operativas | Personal DevOps/propietario | Mientras exista el dispositivo; baja = borrado |
| Cabecera `User-Agent` | `impersonation.session.device_info` | Seguridad | Administradores | = auditoría |
| Cobros: id de organización, importe, moneda, ids de transacción del proveedor, URL de pago (sin datos de tarjeta ni correo) | `payments.payment` | Cobro y conciliación | Organizaciones | Obligación tributaria/contable ❓ |
| Datos de pago del cliente (tarjeta, correo, país) | Stripe / Nuvei (encargados; **no** se almacenan aquí) | Procesar el pago | Pagadores | Según contrato con el proveedor; documentar como encargado y transferencia internacional ❓ |
| Datos comerciales de la organización (nombre, slug) | `organizations.*` | Contrato | Persona jurídica (puede incluir persona natural) | Vigencia contractual + plazo legal ❓ |

## 3. Retención (propuesta a validar con asesoría legal)
| Dato | Plazo propuesto | Mecanismo |
|---|---|---|
| Auditoría | 24 meses en caliente → luego archivo cifrado o borrado | `ops/retention.sql` (borra particiones mensuales completas, rol `management_migrator`) |
| Outbox de notificaciones | 7 d enviadas / 30 d muertas | Automático (`purge`) |
| Sesiones de impersonación | = auditoría | `ops/retention.sql` (opcional) |
| Incidentes | 24 meses tras cierre ❓ | Manual/por definir |
| Facturas | Plazo tributario aplicable ❓ | **No borrar** sin política |

## 4. Derechos de los titulares (LOPDP)
Acceso, rectificación, supresión, portabilidad, oposición: ✘ **sin procedimiento ni endpoints**. Como Management guarda ids opacos, el grueso reside en las apps. Pendiente: procedimiento, responsable (DPO), plazos de respuesta y mecanismo de supresión/seudonimización en auditoría (hoy es append-only: la supresión implica seudonimizar por política, no borrar filas).

## 5. Plantilla — registro de actividades de tratamiento
| Actividad | Responsable / encargado | Base legal | Categorías de datos | Destinatarios | Transferencias internacionales | Plazo | Medidas |
|---|---|---|---|---|---|---|---|
| (ej.) Alertas push al propietario | Responsable: STUVVION | Interés legítimo / ejecución del servicio ❓ | Token de dispositivo | Google (FCM) como encargado | Sí (EE. UU.) — evaluar cláusulas/contrato ❓ | Hasta baja del dispositivo | Contenido genérico, token no expuesto |

## 6. Matriz ISO (resumen de brechas prioritarias)
| Prioridad | Acción | Norma |
|---|---|---|
| Alta | Cifrado en reposo, backups con restauración probada, MFA obligatorio a `platform-*` | 27001 A.8.13/A.8.24/A.8.5 |
| Alta | Escaneo de vulnerabilidades en CI, política de parches | 27001 A.8.8 |
| Media | SIEM/almacenamiento inmutable de auditoría; procedimiento de incidentes y simulacros | A.8.15, A.5.24 |
| Media | Procedimiento de derechos de titulares, DPO, registro de tratamiento, contratos con encargados (Google, hosting) | 27701, LOPDP |
| Baja | BIA/RPO/RTO | 22301 |


## Registros de cumplimiento implementados (V20)
API `/api/v1/platform/privacy/**` (lectura `privacy:read`, escritura `privacy:write`; todo auditado, nunca se borra):
- **Tratamientos (RoPA / inventario de datos):** finalidad, base legal, categorías, titulares, destinatarios, encargados, retención, transferencias internacionales, medidas de seguridad y responsable. **Debe poblarlo la organización** con su realidad: el sistema solo da dónde registrarlo.
- **Solicitudes de titulares:** acceso, rectificación, eliminación, oposición, portabilidad, limitación, decisiones automatizadas. Plazo de respuesta configurable (`PRIVACY_REQUEST_DUE_DAYS`, 15 por defecto), marca de vencidas, cierre con resolución obligatoria.
- **Brechas:** registro con plazo de notificación a la autoridad (`PRIVACY_BREACH_NOTIFY_HOURS`, 120 por defecto), detección de notificación tardía, contención y causa raíz.
- **Retención técnica:** sesiones vencidas/revocadas (90 días) y tokens de un solo uso (7 días) se purgan a diario. La auditoría es inmutable por diseño: su retención se gestiona por particiones (`ops/retention.sql`).
- Los plazos por defecto son **valores de trabajo**: confirmar con asesor legal y la normativa vigente **[VERIFICAR]**.
- **Sigue siendo necesario (no lo resuelve el código):** poblar y aprobar el RoPA, políticas y avisos de privacidad, contratos con encargados, evaluaciones de impacto, designación de delegado si aplica, notificación real a la autoridad, evidencia de operación sostenida y auditoría formal. Esto NO constituye certificación ni cumplimiento legal.
