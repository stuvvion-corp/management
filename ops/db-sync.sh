#!/usr/bin/env bash
# Usage: ops/db-sync.sh <dev|prod|ha> [sync|grants-check]
#   sync          runs the SAME ops/postgres/init/01-roles.sh inside the container, then verifies login
#   grants-check  after Flyway: lists schemas/tables management_app cannot read
set -euo pipefail
cd "$(dirname "$0")/.."

env_name="${1:?usage: ops/db-sync.sh <dev|prod|ha> [sync|grants-check]}"
action="${2:-sync}"

case "$env_name" in
  dev)  files=(-f docker-compose.dev.yml) ;;
  prod) files=(-f docker-compose.prod.yml) ;;
  ha)   files=(-f docker-compose.ha.yml) ;;
  *) echo "unknown environment: $env_name" >&2; exit 64 ;;
esac

[ -f .env ] || { echo ".env not found" >&2; exit 1; }
set -a; source .env; set +a

dc=(docker compose "${files[@]}" --env-file .env)
"${dc[@]}" ps --status running --services | grep -qx postgres \
  || { echo "postgres is not running (start it: ops/up.sh $env_name)" >&2; exit 2; }

pgexec=("${dc[@]}" exec -T
  -e "DB_SUPERUSER_PASSWORD=${DB_SUPERUSER_PASSWORD:?}"
  -e "DB_MIGRATOR_USER=${DB_MIGRATOR_USER:-management_migrator}"
  -e "DB_MIGRATOR_PASSWORD=${DB_MIGRATOR_PASSWORD:?}"
  -e "DB_APP_PASSWORD=${DB_APP_PASSWORD:?}"
  -e "DB_READONLY_PASSWORD=${DB_READONLY_PASSWORD:?}"
  postgres)

case "$action" in
  sync)
    if [ -n "${DB_PASSWORD:-}" ] && [ "$DB_PASSWORD" != "$DB_APP_PASSWORD" ]; then
      echo "FAIL  DB_PASSWORD != DB_APP_PASSWORD (same role, must match)" >&2; exit 1
    fi
    "${pgexec[@]}" sh /docker-entrypoint-initdb.d/01-roles.sh
    # Login over TCP (scram); the unix socket is trust and would accept any password.
    "${pgexec[@]}" sh -c '
      host="$(hostname -i | awk "{print \$1}")"; rc=0
      chk() { if out="$(PGPASSWORD="$2" psql -X -qAt -h "$host" -U "$1" -d "$POSTGRES_DB" -c "select current_user" 2>&1)"; then echo "ok    login $1"; else echo "FAIL  login $1: $out" >&2; rc=1; fi; }
      chk "$DB_MIGRATOR_USER" "$DB_MIGRATOR_PASSWORD"
      chk management_app      "$DB_APP_PASSWORD"
      chk management_readonly "$DB_READONLY_PASSWORD"
      exit $rc'
    ;;
  grants-check)
    out="$("${pgexec[@]}" sh -c 'psql -X -qAt -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' <<'SQL'
SELECT 'schema without USAGE: ' || nspname FROM pg_namespace
WHERE nspname !~ '^pg_' AND nspname NOT IN ('information_schema','public')
  AND NOT has_schema_privilege('management_app', oid, 'USAGE')
UNION ALL
SELECT 'table without SELECT: ' || n.nspname || '.' || c.relname
FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE c.relkind IN ('r','p') AND n.nspname !~ '^pg_' AND n.nspname NOT IN ('information_schema','public')
  AND NOT has_table_privilege('management_app', c.oid, 'SELECT')
ORDER BY 1;
SQL
)"
    if [ -n "$out" ]; then
      echo "$out" >&2
      echo "FAIL  management_app lacks privileges (extend db/migration/afterMigrate__grants.sql)" >&2
      exit 1
    fi
    echo "ok    management_app can read every schema/table"
    ;;
  *) echo "usage: ops/db-sync.sh <env> [sync|grants-check]" >&2; exit 64 ;;
esac