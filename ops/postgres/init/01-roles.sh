#!/bin/sh
# SINGLE source of truth for DB roles. Idempotent.
# Runs (1) automatically on first volume init (docker-entrypoint-initdb.d)
#      (2) on demand via ops/db-sync.sh, executing this same file in the container.
# Table privileges are applied by Flyway (afterMigrate__grants.sql).
set -eu
: "${POSTGRES_USER:?}" "${DB_SUPERUSER_PASSWORD:?}" "${DB_MIGRATOR_PASSWORD:?}" "${DB_APP_PASSWORD:?}" "${DB_READONLY_PASSWORD:?}"
DB="${POSTGRES_DB:-management}"
MIGRATOR="${DB_MIGRATOR_USER:-management_migrator}"

psql -X -q -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$DB" \
  -v su_user="$POSTGRES_USER" -v su_password="$DB_SUPERUSER_PASSWORD" \
  -v dbname="$DB" -v migrator="$MIGRATOR" -v migrator_password="$DB_MIGRATOR_PASSWORD" \
  -v app_password="$DB_APP_PASSWORD" -v readonly_password="$DB_READONLY_PASSWORD" <<'SQL'
SET client_min_messages = warning;

SELECT format('CREATE ROLE %I LOGIN', r)
FROM unnest(ARRAY[:'migrator', 'management_app', 'management_readonly']) AS t(r)
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = r)
\gexec

ALTER ROLE :"su_user"          WITH PASSWORD :'su_password';
ALTER ROLE :"migrator"         WITH LOGIN PASSWORD :'migrator_password';
ALTER ROLE management_app      WITH LOGIN PASSWORD :'app_password';
ALTER ROLE management_readonly WITH LOGIN PASSWORD :'readonly_password';

GRANT CONNECT ON DATABASE :"dbname" TO :"migrator", management_app, management_readonly;
GRANT CREATE  ON DATABASE :"dbname" TO :"migrator";
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE, CREATE ON SCHEMA public TO :"migrator";
GRANT pg_monitor TO management_readonly;

ALTER ROLE management_app SET statement_timeout = '5s';
ALTER ROLE management_app SET idle_in_transaction_session_timeout = '10s';
ALTER ROLE management_app SET lock_timeout = '3s';
ALTER ROLE management_readonly SET statement_timeout = '30s';
SQL