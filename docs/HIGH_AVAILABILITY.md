> **Nota 2026-11-26 (ADR-006):** ya no existe Keycloak ni ningún otro proveedor de identidad externo; lo que este documento diga sobre él es histórico. Las cuentas de servicio las emite Management (`SERVICE_ACCOUNTS.md`).

# Alta disponibilidad — guía (NO desplegada)

> Esto describe **cómo** llevar el stack a HA y qué es verdad hoy. `docker-compose.prod.yml` es **un solo nodo**: no tiene HA. No lo presentes como tal en una auditoría.

## 1. Qué ya favorece la HA (en el código)
- API **sin estado de sesión**: JWT validado localmente, caché en Redis (o Caffeine por réplica), rate limit en Redis. Se pueden ejecutar N réplicas.
- Tareas programadas seguras con varias réplicas: **candado distribuido** (`ops.scheduler_lock`, arrendamiento con reloj de la BD) en expiraciones, push, conciliación y retención; push además usa `SKIP LOCKED`; las particiones de auditoría son idempotentes. Si una réplica muere con el candado, otra retoma al vencer el arrendamiento (120 s–15 min según la tarea).
- Apagado ordenado (`server.shutdown=graceful`), health `readiness` con R2DBC.
- Redis **fail-open**: si cae, se degrada (BD directa y sin rate limit distribuido), no se cae la API.

## 2. Escalado de la API (paso 1, el más barato)
**Ya incluido:** `docker compose -f docker-compose.prod.yml -f docker-compose.ha.yml up -d` (2 réplicas; Caddy con `least_conn` y health `readiness`). Falta verificarlo con una prueba de caída real (matar una réplica con tráfico) y guardar la evidencia.
Con Compose en un host: `docker compose -f docker-compose.prod.yml up -d --scale management=2`. Caddy debe balancear (`reverse_proxy management:8080` resuelve ambos por DNS; añade `lb_policy least_conn` y `health_uri /actuator/health/readiness`). Sigue siendo un host: protege contra un fallo de proceso, **no** de máquina.

## 3. Componentes con estado
| Componente | Hoy | Para HA real |
|---|---|---|
| PostgreSQL | 1 contenedor | Servicio gestionado con réplica y failover (RDS/Cloud SQL) **o** Patroni + 2 réplicas; PITR y backups probados (`docs/OPERATIONS.md`). RPO/RTO objetivo: definirlos y medirlos. |
| Redis | 1 contenedor | Sentinel (3 nodos) o servicio gestionado. La API tolera su caída. |
| Caddy | 1 contenedor | Balanceador externo / IP flotante / DNS con health-checks. |
| Prometheus/Alertmanager | 1 | Dos Prometheus idénticos + clúster de Alertmanager (`--cluster.peer`). Vigilancia externa de que Alertmanager vive (heartbeat). |

## 4. Dependencia crítica: las apps de producto
CMS/Ecommerce **no** deben bloquearse si Management cae: caché de entitlements con TTL y política fail-open/fail-closed documentada (`docs/ARCHITECTURE.md`). Management cae → incidentes/push dejan de funcionar: mantener un canal de alerta **externo e independiente** (correo/SMS desde Alertmanager o un monitor externo).

## 5. Continuidad (ISO 22301 — pendiente)
Falta: BIA, RPO/RTO acordados, ejercicio de restauración con evidencia, plan de comunicación de incidentes.
