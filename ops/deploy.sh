#!/usr/bin/env bash
set -euo pipefail
cd /opt/management
NEW="${1:?uso: ops/deploy.sh vX.Y.Z}"
set -a; source ./.env; set +a
C="docker compose -f docker-compose.prod.yml -f docker-compose.oci.yml --env-file .env"
PREV="${APP_VERSION:-}"
setver() { if grep -q "^APP_VERSION=" .env; then sed -i "s/^APP_VERSION=.*/APP_VERSION=$1/" .env; else echo "APP_VERSION=$1" >> .env; fi; }
healthy() {
  local ids id; ids=$($C ps -q management) || return 1
  [ -n "$ids" ] || return 1
  for id in $ids; do
    [ "$(docker inspect -f '{{.State.Health.Status}}' "$id")" = healthy ] || return 1
  done
}

./ops/backup.sh                                  # las migraciones son hacia adelante: copia antes de tocar
setver "$NEW"
$C pull management
$C up -d --no-build management
for _ in $(seq 1 48); do healthy && break; sleep 5; done

if healthy && curl -fsS "https://$API_HOST/actuator/health/readiness" >/dev/null; then
  echo "OK $PREV -> $NEW"; exit 0
fi
echo "$NEW failed; reverting to $PREV" >&2
setver "$PREV"; $C up -d --no-build management
echo "If $NEW applied an incompatible migration, an image rollback is not enough: restore the previous dump." >&2
exit 1