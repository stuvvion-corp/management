#!/usr/bin/env bash
# Usage: ops/up.sh <dev|prod|ha> [--observability] [--build] [--run]
#   1. validates .env keys   2. starts postgres   3. syncs roles + verifies login
#   4. starts the rest       5. (--run, dev only) ./gradlew bootRun
set -euo pipefail
cd "$(dirname "$0")/.."

env_name="${1:?usage: ops/up.sh <dev|prod|ha> [--observability] [--build] [--run]}"
shift

case "$env_name" in
  dev)  files=(-f docker-compose.dev.yml) ;;
  prod) files=(-f docker-compose.prod.yml) ;;
  ha)   files=(-f docker-compose.ha.yml) ;;
  *) echo "unknown environment: $env_name" >&2; exit 64 ;;
esac

profile_args=""; build_args=""; run=0
for a in "$@"; do
  case "$a" in
    --observability) profile_args="--profile observability" ;;
    --build) build_args="--build" ;;
    --run) run=1 ;;
    *) echo "unknown option: $a" >&2; exit 64 ;;
  esac
done

[ -f .env ] || { echo ".env not found" >&2; exit 1; }
./fill-secrets.sh --check
set -a; source .env; set +a

dc=(docker compose "${files[@]}" --env-file .env)

# shellcheck disable=SC2086
"${dc[@]}" $profile_args up -d --wait postgres
./ops/db-sync.sh "$env_name" sync
# shellcheck disable=SC2086
"${dc[@]}" $profile_args up -d $build_args

if [ "$run" -eq 1 ]; then
  [ "$env_name" = dev ] || { echo "--run is only valid for dev" >&2; exit 64; }
  exec ./gradlew bootRun
fi