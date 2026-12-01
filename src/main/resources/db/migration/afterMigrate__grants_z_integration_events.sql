-- Se ejecuta DESPUÉS de afterMigrate__grants_platform_ops.sql (orden alfabético): la tabla de eventos es solo-inserción.
DO $grants$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'management_app') THEN
        REVOKE UPDATE, DELETE, TRUNCATE ON integrations.install_event FROM management_app;
        GRANT SELECT, INSERT ON integrations.install_event TO management_app;
    END IF;
END
$grants$;
