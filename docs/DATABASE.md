# Base de datos (PostgreSQL 17)

Un esquema por contexto; ningún contexto lee tablas de otro. Dinero en **unidades menores (bigint) + moneda ISO**; ids UUID v7; tiempos `timestamptz` UTC.

| Esquema | Tablas | Notas |
|---|---|---|
| organizations | organization | slug único, `status`, `version` (concurrencia optimista) |
| catalog | application | semilla: stuvgraph, stuvcommerce, stuvfit, stuvfact, stuverp |
| audit | audit_event (particionada por mes) + audit_event_default | solo-inserción (trigger y permisos) |
| plans | entitlement_definition, plan, plan_version, plan_version_entitlement | versiones inmutables tras publicar; planes privados con `organization_id` |
| entitlements | subscription, subscription_event | una suscripción viva por (org, app); historial solo-inserción |
| metering | metric, usage_event, usage_aggregate, period_close | idempotencia PK (app_key, event_id); agregado mensual por upsert |
| billing | rate, invoice, invoice_line | corrida idempotente por (org, app, periodo); estados DRAFT→ISSUED→PAID/VOID |

## Migraciones (Flyway, hacia adelante)
V1 base y organizaciones · V2 catálogo · V3 auditoría particionada · V4 planes y suscripciones · V5 ciclo de vida y eventos · V6 política de fallo de entitlements · V7 consumo · V8 facturación · V9 mantenimiento de particiones. `afterMigrate__grants.sql` aplica permisos mínimos tras cada migración (idempotente). Nunca editar una migración aplicada: crear la siguiente (V10…).

## Roles
| Rol | Uso | Permisos |
|---|---|---|
| management_migrator | solo Flyway | dueño de esquemas, DDL |
| management_app | runtime de la API | DML mínimo por tabla; sin DELETE/TRUNCATE en tablas de negocio; `statement_timeout=5s`; EXECUTE de `audit.ensure_upcoming_partitions` |
| management_readonly | exporter / soporte | SELECT + `pg_monitor` |
Con Docker los crea `ops/postgres/init/01-roles.sh` (solo al crear el volumen). Sin Docker: `ops/db-roles.sql`.

## Consultas
SQL constante + `bind` (sin concatenar entradas), paginación keyset `(created_at,id)` con índice que coincide con el `ORDER BY`, sin `OFFSET`, páginas acotadas. `NoSqlInjectionRiskTest` vigila el patrón.

## Auditoría y retención
Particiones mensuales: el job diario (`AuditPartitionScheduler`) llama a `audit.ensure_upcoming_partitions(6)` (SECURITY DEFINER). Retención: se descarta una partición antigua (`DROP`) con el rol migrator **según la política de retención aprobada** (pendiente de definir; ver SECURITY.md). Nada en la app borra auditoría.

## Respaldo y restauración
`pg_dump -Fc -U postgres management > backup.dump` (diario, copia fuera del servidor, cifrada). Restaurar en una base vacía: `pg_restore -d management --clean --if-exists backup.dump`, luego arrancar la API (Flyway valida). **Probar la restauración periódicamente.** Para PITR configurar archivado WAL (pendiente).
