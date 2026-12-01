-- Callback idempotente para V18. Credenciales: ningún acceso para el rol de solo lectura.
DO $grants$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'management_app') THEN
        GRANT USAGE ON SCHEMA adminauth TO management_app;
        GRANT SELECT, INSERT, UPDATE ON ALL TABLES IN SCHEMA adminauth TO management_app;
        GRANT DELETE ON adminauth.one_time_token, adminauth.recovery_code, adminauth.session TO management_app; -- sesión: solo la purga por retención
        REVOKE TRUNCATE ON ALL TABLES IN SCHEMA adminauth FROM management_app;
    END IF;
END
$grants$;
