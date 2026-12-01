# GO_LIVE — llevar STUVVION Management a producción

Estado: **2026-11-30**. Esta guía es el procedimiento; `PRODUCTION_READINESS.md` es el semáforo. No se despliega a clientes reales mientras el semáforo tenga P0 abiertos.

## 0. ¿Está listo hoy?
**Código: completo en alcance** (identidad propia admin/cliente/servicio, catálogo, planes, suscripciones, entitlements, uso, facturación, pagos Nuvei+Stripe con página alojada, reembolsos, conciliación, auditoría, privacidad, impersonación con doble aprobación, incidentes, observabilidad, HA).
**Validación: pendiente.** Ningún cambio posterior a V6 se ha compilado ni ejecutado en el entorno de trabajo (sin Gradle ni Docker). **Veredicto: NO-GO hasta cerrar la sección 1 y 2.** Es normal: son comprobaciones que solo se pueden hacer en una máquina con JDK, Docker y credenciales sandbox.

## 1. Puertas de calidad (en CI o en tu máquina; bloqueantes)
| # | Comando / acción | Esperado |
|---|---|---|
| 1 | `./gradlew clean test integrationTest --rerun-tasks` (JDK 25, Docker para Testcontainers) | 0 fallos. Incluye ArchUnit (hexagonal) y `FailedLoginAtomicityIntegrationTest`. |
| 2 | `docker build --build-arg JAVA_VERSION=25 -t stuvvion/management:X.Y.Z .` | Imagen construida. |
| 3 | Arranque contra PostgreSQL 17 vacío | Flyway aplica V1–V25 sin error; `/actuator/health` UP. |
| 4 | `gitleaks detect` | Sin hallazgos. |
| 5 | Pagos sandbox: Nuvei (DMN firmado) y Stripe (webhook firmado, `stripe listen`) → factura pasa a PAID; repetir el webhook no duplica. | Idempotente. |
| 6 | k6: `ops/loadtest/k6-management.js` en staging | Objetivos de PRODUCTION_READINESS (login 20 RPS p95≤600 ms; token 100 RPS p95≤100 ms; SSO 100 RPS p95≤150 ms). |
| 7 | Simulacro de restauración (BACKUP_RESTORE.md) | RTO medido ≤ 2 h. |
Si algo falla, el informe y el log del test son la entrada para el arreglo; no se pasa a la sección 3.

## 2. Pre-requisitos de infraestructura
- Servidor Linux (≥ 4 vCPU/8 GB para Management + observabilidad; o servicios gestionados), Docker Compose v2, dominios `API_HOST` y `GRAFANA_HOST` con DNS al servidor, puertos 80/443 abiertos (solo Caddy).
- PostgreSQL 17 (gestionado recomendado, con PITR y TLS) y Redis 7 con contraseña. Sin puertos públicos.
- Gestor de secretos o `.env` con permisos `600` fuera del repositorio.
- Cuenta SMTP (verificación, reset, facturas) y, si aplica, proyecto FCM.
- Cuentas de pago de producción: Nuvei (`merchant id`, `site id`, `secret`, URL de página de pago de producción, `NUVEI_NOTIFY_URL` público) y Stripe (`sk_live`, `whsec`).

## 3. Secretos (generar únicos; nunca reutilizar los de desarrollo)
```bash
openssl rand -base64 32     # DB_PASSWORD, DB_SUPERUSER_PASSWORD, DB_MIGRATOR_PASSWORD, DB_APP_PASSWORD, DB_READONLY_PASSWORD, REDIS_PASSWORD, METRICS_PASSWORD, GRAFANA_ADMIN_PASSWORD, STUVVION_ALERTMANAGER_SECRET, ADMIN_MFA_ENCRYPTION_KEY
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 | grep -v '^-----' | tr -d '\n'   # ADMIN_JWT_PRIVATE_KEY
```
`./fill-secrets.sh` rellena una plantilla con valores aleatorios (revisar antes de usar). Guardar **`ADMIN_JWT_PRIVATE_KEY` y las claves de firma de tenant/servicio** en una copia segura aparte (BACKUP_RESTORE.md). Rotar cualquier secreto que haya aparecido en un `.env`, zip o chat.

## 4. Despliegue
```bash
git clone <repo> && cd management
cp .env.example .env && chmod 600 .env      # completar: APP_ENV=prod, dominios, DB_*, REDIS_*, JWT_AUDIENCE=stuvvion-management,
                                            # CORS_ALLOWED_ORIGINS (orígenes https exactos del front), OPENAPI_ENABLED=false,
                                            # IMPERSONATION_REQUIRE_APPROVAL=true, ADMIN_APP_URL, SMTP_*, ADMIN_*,
                                            # BOOTSTRAP_ADMIN_EMAIL/PASSWORD (solo primer arranque), TENANT_LAUNCH_STUVGRAPH_URL, TENANT_LAUNCH_STUVCOMMERCE_URL
docker compose -f docker-compose.prod.yml --env-file .env up -d --build        # o -f docker-compose.ha.yml para 2 réplicas
docker compose -f docker-compose.prod.yml ps                                    # todo healthy
curl -fsS https://$API_HOST/actuator/health
```
Roles de BD: `ops/db-roles.sql` (migrador, aplicación, solo lectura). Las migraciones **nunca se editan** una vez publicadas; todo cambio es una `V26+`.
Tras el primer login del `platform-admin` **eliminar** `BOOTSTRAP_ADMIN_*` del `.env`, reiniciar y activar 2FA.

## 5. Configuración inicial de negocio (en este orden)
1. Entrar como `platform-admin` → activar 2FA.
2. **Cuentas de servicio** (`SERVICE_ACCOUNTS.md`): `stuvvion-stuvgraph`, `stuvvion-stuvcommerce` (scopes `tenant:sso:validate entitlements:read usage:write`) y `stuvvion-alertmanager` (`incidents:ingest`). Guardar cada secreto (se muestra una vez) en la app correspondiente.
3. **Catálogo y planes**: apps `stuvgraph` y `stuvcommerce` (ya sembradas en V2), publicar planes (`COMMERCE_PLANS.md`), definir límites (`api.requests.monthly`, `cms.*`, `module.*`) y política de exceso.
4. **Pagos** (`PAYMENTS.md`): `PAYMENTS_ENABLED=true`, `STRIPE_ENABLED`/`NUVEI_ENABLED`, `PAYMENTS_DEFAULT_PROVIDER=NUVEI`, URLs de retorno y webhooks registrados en cada proveedor (HTTPS público). Probar una factura de 1 USD y reembolsarla.
5. **Lanzamiento SSO**: `TENANT_LAUNCH_STUVGRAPH_URL=https://<cms>/management/sso`; `TENANT_LAUNCH_STUVCOMMERCE_URL` equivalente.
6. Alertmanager → webhook de incidentes; Grafana: cambiar la contraseña inicial.
7. Front de administración y portal de cliente: `CORS_ALLOWED_ORIGINS` con su origen exacto.

## 6. Verificación posterior (humo)
`GET /actuator/health` UP · login admin + 2FA · registro/login de cliente de prueba · `POST /api/v1/oauth/token` (cuenta de servicio) → 200 · lanzar StuvGraph desde el portal → entra al panel · pago de prueba → factura PAID · `/v3/api-docs` → 404 · métricas visibles en Grafana · una alerta de prueba crea un incidente.

## 7. Operación continua
Runbooks y checklist: `OPERATIONS.md`. Rotación de secretos de servicio cada 90 días (`graceSeconds=3600`). Simulacro de restauración trimestral. Actualización: imagen nueva → `up -d` (rolling con HA) → migraciones forward-only. Reversión de aplicación: tag anterior; las migraciones **no** se revierten (compatibilidad hacia atrás por diseño).

## 8. Riesgos residuales (aceptados explícitamente o abiertos)
| Riesgo | Estado |
|---|---|
| Código posterior a V6 sin ejecución real | **Abierto (P0)** — puertas 1–3 |
| Pasarelas nunca probadas end-to-end | **Abierto (P0)** — puerta 5 |
| Reembolso/consulta automática de Nuvei | Manual con doble aprobación (aceptado) |
| Cobro recurrente automático (Stripe off-session) | No implementado: la factura se paga con página alojada |
| PostgreSQL/Redis de alta disponibilidad | Delegado al proveedor gestionado |
| Certificaciones ISO/LOPDP | Mapeo de controles (COMPLIANCE.md); **no** hay certificación |
