> **Nota 2026-11-26 (ADR-006):** ya no existe Keycloak ni ningún otro proveedor de identidad externo; lo que este documento diga sobre él es histórico. Las cuentas de servicio las emite Management (`SERVICE_ACCOUNTS.md`).

# Operación y despliegue

## Requisitos
Docker 26+ con Compose v2, dominio(s) con DNS al servidor (puertos 80/443 abiertos), 2 vCPU / 4 GB RAM mínimo.

## Despliegue de producción (primera vez)
```bash
cp .env.example .env        # completar TODOS los secretos (openssl rand -base64 32); API_HOST/GRAFANA_HOST/ACME_EMAIL
docker compose -f docker-compose.prod.yml --env-file .env up -d --build
docker compose -f docker-compose.prod.yml ps        # todos "healthy"/"running"
curl -fsS https://$API_HOST/actuator/health/readiness
```
Después: iniciar sesión con el administrador inicial (bootstrap, ver `AUTHENTICATION.md`) → crear usuarios de plataforma con roles `platform-admin|billing|support` y las cuentas de servicio (`SERVICE_ACCOUNTS.md`) → Grafana en `https://$GRAFANA_HOST`.
Actualizar: `git pull && docker compose -f docker-compose.prod.yml --env-file .env up -d --build management`. Flyway migra al arrancar. **Rollback**: volver a la imagen anterior; las migraciones no se revierten (usar una migración correctiva o restaurar respaldo).

## Variables de entorno
| Variable | Descripción |
|---|---|
| APP_ENV | etiqueta de entorno (logs/métricas) |
| API_HOST, GRAFANA_HOST, ACME_EMAIL | dominios y correo de Let's Encrypt |
| DB_NAME, DB_SUPERUSER_PASSWORD, DB_MIGRATOR_PASSWORD, DB_APP_PASSWORD, DB_READONLY_PASSWORD | Postgres y roles |
| REDIS_PASSWORD | Redis |
| STUVVION_*_SECRET (STUVGRAPH, STUVCOMMERCE, STUVFIT, STUVFACT, STUVERP, CMS) | secretos de cuentas de servicio |
| OPENAPI_ENABLED | expone Swagger UI y `/v3/api-docs` (`false` tras las pruebas) |
| CORS_ALLOWED_ORIGINS | orígenes del cliente web |
| METRICS_PASSWORD | Basic auth de `/actuator/prometheus` |
| TRACING_SAMPLING, OTEL_EXPORTER_OTLP_ENDPOINT | trazas |
| GRAFANA_ADMIN_USER / GRAFANA_ADMIN_PASSWORD | Grafana |
Solo en la API (ya fijadas en compose): `CACHE_PROVIDER`, `REDIS_HOST/PORT/SSL`, `JWT_AUDIENCE`, `DB_HOST/PORT/USER/PASSWORD`, `DB_MIGRATOR_USER/PASSWORD`.

## Tareas habituales
- Logs: `docker compose -f docker-compose.prod.yml logs -f management`
- Respaldo: ver docs/DATABASE.md (programar con cron; copiar fuera del servidor).
- Rotar secreto de Postgres: `ALTER ROLE management_app PASSWORD '...'`, actualizar `.env`, `up -d management`.
- Rotar secreto de cliente de servicio: rotar con `POST /api/v1/platform/service-accounts/{clientId}/rotate` y actualizar la app cliente.
- Ver particiones de auditoría: `\dt audit.*` (el job crea 6 meses por adelantado).

## Runbooks
| Síntoma | Acción |
|---|---|
| 5xx altos / `ManagementDown` | `logs management`; comprobar Postgres (`pg_up`) y migraciones fallidas; redeploy anterior |
| Latencia alta | Grafana (pool R2DBC, conexiones PG); consultas lentas en logs de Postgres (>500 ms) |
| Redis caído | La API sigue (fail-open); restaurar Redis; sin rate limit compartido mientras tanto |
| 401 masivos | Issuer/audiencia o reloj; revisar `JWT_AUDIENCE` y la hora del servidor |
| Muchos 429 | Revisar cliente abusivo; ajustar `management.ratelimit.*` |

## Checklist de producción
1. `.env` con TODOS los secretos únicos (`openssl rand -base64 32`); nunca reutilizar los valores de desarrollo; fuera de git (`.gitignore`).
2. DNS de `API_HOST`, `GRAFANA_HOST` apuntando al servidor (Caddy emite TLS); puertos 80/443 abiertos y 5433/6379/8180/9090 **no** expuestos.
3. `OPENAPI_ENABLED=false`, `CORS_ALLOWED_ORIGINS` con los orígenes exactos (https), `IMPERSONATION_REQUIRE_APPROVAL=true`, `IMPERSONATION_PROTECTED_SUBJECTS` con los `sub` de los administradores.
4. Crear los usuarios de plataforma y activar TOTP para `platform-admin` (autoservicio en `/api/v1/me/account/two-factor`).
5. Pagos (opcional): `PAYMENTS_ENABLED=true`, `PAYMENTS_SUCCESS_URL/CANCEL_URL`; Stripe: claves **live** y webhook `https://<API_HOST>/api/v1/payments/webhooks/stripe` (eventos `checkout.session.completed`, `checkout.session.async_payment_succeeded`, `checkout.session.async_payment_failed`, `checkout.session.expired`) con su `STRIPE_WEBHOOK_SECRET`; Nuvei Ecuador (Paymentez): `NUVEI_APP_CODE`/`NUVEI_APP_KEY` (credenciales SERVER), `NUVEI_LINK_TO_PAY_BASE_URL` y `NUVEI_CARDS_BASE_URL` de producción, y entregar a Nuvei la URL de callback `https://<API_HOST>/api/v1/payments/webhooks/nuvei`. Probar primero en sandbox ([PAYMENTS.md](PAYMENTS.md)).
6. Push (opcional): `PUSH_PROVIDER=fcm` y `./secrets/fcm-service-account.json`.
7. Primer arranque: `docker compose -f docker-compose.prod.yml --env-file .env up -d --build`; todos los servicios `healthy`; `curl -fsS https://$API_HOST/actuator/health/readiness`.
8. Respaldos de Postgres programados y **restauración probada** antes de recibir datos reales; alertas de Alertmanager con un receptor real.
9. Antes de cada despliegue: `./gradlew build integrationTest` en verde (Docker disponible para Testcontainers).
