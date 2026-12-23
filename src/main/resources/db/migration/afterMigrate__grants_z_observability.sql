-- Callback idempotente para V36. DELETE solo aquí: el registro de peticiones caduca.
DO $grants$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'management_app') THEN
        GRANT USAGE ON SCHEMA observability TO management_app;
        GRANT SELECT, INSERT, DELETE ON observability.request_log TO management_app;
        REVOKE TRUNCATE ON observability.request_log FROM management_app;
    END IF;
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'management_readonly') THEN
        GRANT USAGE ON SCHEMA observability TO management_readonly;
        GRANT SELECT ON observability.request_log TO management_readonly;
    END IF;
END
$grants$;
