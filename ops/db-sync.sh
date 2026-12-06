#!/usr/bin/env bash
# Usage: ops/db-sync.sh <dev|prod|ha> [sync|grants-check]
# Syncs DB role passwords/privileges with .env and verifies login. Idempotent.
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
# .env wins over stale variables exported in the current shell (compose gives the shell precedence).
set -a; source .env; set +a

dc=(docker compose "${files[@]}" --env-file .env)
"${dc[@]}" ps --status running --services | grep -qx postgres \
  || { echo "postgres is not running (start it: ops/up.sh $env_name)" >&2; exit 2; }

exec "${dc[@]}" exec -T \
  -e "DB_SUPERUSER_PASSWORD=${DB_SUPERUSER_PASSWORD:?}" \
  -e "DB_MIGRATOR_USER=${DB_MIGRATOR_USER:-management_migrator}" \
  -e "DB_MIGRATOR_PASSWORD=${DB_MIGRATOR_PASSWORD:?}" \
  -e "DB_APP_PASSWORD=${DB_APP_PASSWORD:?}" \
  -e "DB_PASSWORD=${DB_PASSWORD:-}" \
  -e "DB_READONLY_PASSWORD=${DB_READONLY_PASSWORD:?}" \
  postgres sh /sync-roles.sh "$action"