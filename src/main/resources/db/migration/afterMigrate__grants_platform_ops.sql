-- Callback de Flyway (idempotente) para los esquemas operativos V10-V14. Se ejecuta DESPUÉS de afterMigrate__grants.sql (orden alfabético).
DO $grants$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'management_app') THEN
        GRANT USAGE ON SCHEMA approvals, impersonation, incidents, notifications, integrations TO management_app;

        -- aprobaciones, impersonación, integraciones: crear/leer/actualizar estado; nunca borrar
        GRANT SELECT, INSERT, UPDATE ON ALL TABLES IN SCHEMA approvals, impersonation, integrations TO management_app;
        REVOKE DELETE, TRUNCATE ON ALL TABLES IN SCHEMA approvals, impersonation, integrations FROM management_app;

        -- incidentes: la línea de tiempo es solo-inserción también por permisos (además del trigger)
        GRANT SELECT, INSERT, UPDATE ON incidents.incident TO management_app;
        GRANT SELECT, INSERT ON incidents.incident_event TO management_app;
        REVOKE DELETE, TRUNCATE ON ALL TABLES IN SCHEMA incidents FROM management_app;

        -- notificaciones: baja de dispositivos y purga de la outbox requieren DELETE
        GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA notifications TO management_app;
        REVOKE TRUNCATE ON ALL TABLES IN SCHEMA notifications FROM management_app;
    END IF;

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'management_readonly') THEN
        GRANT USAGE ON SCHEMA approvals, impersonation, incidents, integrations TO management_readonly;
        GRANT SELECT ON ALL TABLES IN SCHEMA approvals, incidents, integrations TO management_readonly;
        -- impersonación: sin token_hash; notificaciones: sin acceso (contienen tokens de dispositivo)
        GRANT SELECT (id, actor_id, target_user_id, organization_id, app_key, reason, status, device_info, approval_id, started_at, expires_at, ended_at, ended_by)
            ON impersonation.session TO management_readonly;
    END IF;
END
$grants$;
