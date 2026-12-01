-- Callback idempotente para V20. Nunca DELETE: son registros de cumplimiento. El rol de solo lectura NO ve el contacto de los titulares.
DO $grants$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'management_app') THEN
        GRANT USAGE ON SCHEMA privacy TO management_app;
        GRANT SELECT, INSERT, UPDATE ON ALL TABLES IN SCHEMA privacy TO management_app;
        REVOKE DELETE, TRUNCATE ON ALL TABLES IN SCHEMA privacy FROM management_app;
    END IF;
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'management_readonly') THEN
        GRANT USAGE ON SCHEMA privacy TO management_readonly;
        GRANT SELECT ON privacy.processing_activity, privacy.breach TO management_readonly;
    END IF;
END
$grants$;
