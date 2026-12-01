-- Maintenance of audit partitions WITHOUT granting DDL permissions to the runtime role.
-- The function is SECURITY DEFINER (it executes as its owner, management_migrator), with a fixed search_path,
-- and it can only be invoked by management_app (see afterMigrate__grants.sql). It is idempotent.
CREATE FUNCTION audit.ensure_upcoming_partitions(months_ahead integer DEFAULT 6)
RETURNS integer
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, audit
AS $$
DECLARE
    first_month date := date_trunc('month', now())::date;
    created integer := 0;
    part_name text;
BEGIN
    IF months_ahead < 0 OR months_ahead > 36 THEN
        RAISE EXCEPTION 'months_ahead must be between 0 and 36';
    END IF;
    FOR i IN 0..months_ahead LOOP
        part_name := format('audit_event_%s', to_char((first_month + (i || ' month')::interval)::date, 'YYYY_MM'));
        IF to_regclass(format('audit.%I', part_name)) IS NULL THEN
            PERFORM audit.ensure_month_partition((first_month + (i || ' month')::interval)::date);
            created := created + 1;
        END IF;
    END LOOP;
    RETURN created;
END
$$;

REVOKE ALL ON FUNCTION audit.ensure_upcoming_partitions(integer) FROM PUBLIC;
COMMENT ON FUNCTION audit.ensure_upcoming_partitions(integer) IS
    'Create the missing monthly partitions for audit.audit_event (current month + N). Called daily by the application.';

-- Retention rules: audit retention is enforced via partition DROP from the operations role (ops/retention.sql), never from the application.
