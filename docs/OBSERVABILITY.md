# Observabilidad

| Señal | Cómo |
|---|---|
| Métricas | `/actuator/prometheus` (Basic: usuario `prometheus`, `METRICS_PASSWORD`) → Prometheus → Grafana. Etiquetas `application`, `env`. |
| Dashboard | "STUVVION Management — API" (provisionado): req/s, 5xx %, latencia p50/p95/p99, estados, heap, CPU, pool R2DBC, conexiones PG, Redis, 429. |
| Alertas | `ops/prometheus/alerts.yml`: ManagementDown, HighErrorRate, HighLatencyP95, RateLimitingActive, JvmHeapHigh, PostgresDown, PostgresConnectionsHigh, RedisDown. Hoy visibles en Prometheus/Grafana; **notificaciones requieren Alertmanager (pendiente)**. |
| Salud | `/actuator/health/liveness` y `/readiness` (readiness = BD). Redis no cuenta (fail-open). |
| Trazas | OTLP si `OTEL_EXPORTER_OTLP_ENDPOINT`; `TRACING_SAMPLING` (0.1 prod). |
| Logs | JSON ECS en stdout (prod). Sin tokens ni PII. Recolector pendiente. |
| Registro de peticiones | Tabla `observability.request_log` + `GET /api/v1/platform/observability/*` (pantalla Observabilidad de Manager). 60 días por defecto (`OBSERVABILITY_RETENTION`). |
| Auditoría | Tabla `audit.audit_event` + `GET /api/v1/audit-events` (separada de logs y métricas). |
Local con observabilidad: `docker compose -f docker-compose.dev.yml --env-file .env.dev --profile observability up -d` → Prometheus :9090, Grafana :3000 (admin/admin).
