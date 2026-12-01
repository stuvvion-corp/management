-- Retención de auditoría: elimina particiones MENSUALES completas más antiguas que :keep_months.
-- EJECUTAR MANUALMENTE (o por cron) con el rol management_migrator; management_app NO puede borrar (append-only).
-- IRREVERSIBLE: archiva antes (pg_dump de la partición) si la política lo exige. Uso:
--   psql -v keep_months=24 -f ops/retention.sql "$DATABASE_URL_MIGRATOR"
\if :{?keep_months}
\else
\set keep_months 24
\endif
-- psql no sustituye variables dentro de $$...$$: se pasa por un parámetro de sesión.
SELECT (date_trunc('month', now()) - make_interval(months => :keep_months))::date AS cutoff \gset
    SET retention.cutoff = :'cutoff';
DO $retention$
DECLARE
cutoff date := current_setting('retention.cutoff')::date;
    part   record;
    part_month date;
BEGIN
FOR part IN
SELECT c.relname
FROM pg_inherits i
         JOIN pg_class c ON c.oid = i.inhrelid
         JOIN pg_class p ON p.oid = i.inhparent
         JOIN pg_namespace n ON n.oid = p.relnamespace
WHERE n.nspname = 'audit' AND p.relname = 'audit_event' AND c.relname ~ '^audit_event_[0-9]{4}_[0-9]{2}$'
    LOOP
        part_month := to_date(substring(part.relname from '[0-9]{4}_[0-9]{2}$'), 'YYYY_MM');
IF part_month < cutoff THEN
            RAISE NOTICE 'dropping audit partition %', part.relname;
EXECUTE format('ALTER TABLE audit.audit_event DETACH PARTITION audit.%I', part.relname);
EXECUTE format('DROP TABLE audit.%I', part.relname);
END IF;
END LOOP;
END
$retention$;