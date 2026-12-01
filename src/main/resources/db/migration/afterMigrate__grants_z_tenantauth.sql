-- Callback idempotente para V22. Credenciales de clientes: ningún acceso para el rol de solo lectura.
DO $grants$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'management_app') THEN
        GRANT USAGE ON SCHEMA tenantauth TO management_app;
        GRANT SELECT, INSERT, UPDATE ON ALL TABLES IN SCHEMA tenantauth TO management_app;
        GRANT DELETE ON tenantauth.one_time_token, tenantauth.session TO management_app; -- solo la purga por retención
        REVOKE TRUNCATE ON ALL TABLES IN SCHEMA tenantauth FROM management_app;
    END IF;
END
$grants$;
