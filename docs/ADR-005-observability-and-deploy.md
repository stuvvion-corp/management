> **Nota 2026-11-26 (ADR-006):** ya no existe Keycloak ni ningún otro proveedor de identidad externo; lo que este documento diga sobre él es histórico. Las cuentas de servicio las emite Management (`SERVICE_ACCOUNTS.md`).

# ADR-005 — Observabilidad y despliegue en contenedores

Estado: aceptado.

## Decisiones
- **Métricas**: Micrometer → Prometheus (`/actuator/prometheus`, HTTP Basic con usuario `prometheus`; sin `METRICS_PASSWORD` el endpoint es inaccesible). Etiquetas comunes `application`, `env`. Histogramas de latencia para p50/p95/p99.
- **Dashboards y alertas**: Grafana con datasource y dashboard aprovisionados (`ops/grafana`); reglas en `ops/prometheus/alerts.yml`. Exportadores de Postgres y Redis.
- **Trazas**: Micrometer Tracing → OTLP (`OTEL_EXPORTER_OTLP_ENDPOINT`, muestreo `TRACING_SAMPLING`). Backend de trazas (Tempo/Jaeger) pendiente de elegir.
- **Logs**: JSON ECS a stdout en prod; recolección (Loki/ELK) pendiente. Nunca se registran tokens, contraseñas ni PII.
- **Contenedor**: imagen multi-stage (JDK 25 build, JRE 25 runtime), capas de Spring Boot, usuario no root, `read_only` + `tmpfs /tmp`, `cap_drop ALL`, `tini`, healthcheck sobre readiness, apagado ordenado 30 s.
- **Red**: solo Caddy publica 80/443 (TLS automático). `/actuator/*` salvo `health` devuelve 404 en el borde. Redes `backend` y `monitoring` internas.
- **Despliegue**: `docker compose -f docker-compose.prod.yml up -d --build`; Flyway migra al arrancar (rol migrator). Rollback: redeploy de la imagen anterior; las migraciones son hacia adelante (ver docs/OPERATIONS.md).

## Pendiente
Alertmanager (notificaciones), backend de trazas, recolección de logs, WAF/CDN, HA de Postgres/Redis.
