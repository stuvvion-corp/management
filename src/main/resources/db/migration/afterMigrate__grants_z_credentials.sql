-- Idempotent callback for V28. Credentials: no access for the read-only role; the history is INSERT/SELECT only.
DO $grants$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'management_app') THEN
        GRANT USAGE ON SCHEMA credentials TO management_app;
        GRANT SELECT, INSERT, UPDATE, DELETE ON credentials.credential TO management_app;
        REVOKE TRUNCATE ON credentials.credential FROM management_app;
        GRANT SELECT, INSERT ON credentials.credential_change TO management_app;
        REVOKE UPDATE, DELETE, TRUNCATE ON credentials.credential_change FROM management_app;
    END IF;
END
$grants$;
