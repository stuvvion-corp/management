#!/usr/bin/env bash
# Fills/rotates secrets of an env file and validates its keys against the template.
# Usage: ./fill-secrets.sh [--check] [--rotate] [--rotate-mfa] [--no-sync] [--template FILE] [env-file]
#   (default)     fill empty secrets only; existing values are never overwritten
#   --check       only compare keys against the template
#   --rotate      regenerate every generable secret, except ADMIN_MFA_ENCRYPTION_KEY
#   --rotate-mfa  with --rotate, also regenerate ADMIN_MFA_ENCRYPTION_KEY (invalidates enrolled TOTP)
#   --no-sync     do not run ops/db-sync.sh after changing DB_* secrets
set -euo pipefail
umask 077

mode=fill
rotate_mfa=0
sync_db=1
db_changed=0
template=".env.example"
file=".env"
while [ $# -gt 0 ]; do
  case "$1" in
    --check) mode=check ;;
    --rotate) mode=rotate ;;
    --rotate-mfa) rotate_mfa=1 ;;
    --no-sync) sync_db=0 ;;
    --template) template="${2:?--template needs a file}"; shift ;;
    *) file="$1" ;;
  esac
  shift
done

[ -f "$file" ] || { echo "File not found: $file" >&2; exit 1; }
command -v openssl >/dev/null || { echo "openssl is required" >&2; exit 1; }

keys() { sed -n 's/^\([A-Z][A-Z0-9_]*\)=.*/\1/p' "$1"; }
current() { sed -n "s/^$1=//p" "$file" | head -n1; }
has_key() { grep -q "^$1=" "$file"; }

check() {
  [ -f "$template" ] || { echo "Template not found: $template" >&2; return 1; }
  local missing extra dups
  missing="$(comm -13 <(keys "$file" | sort -u) <(keys "$template" | sort -u))"
  extra="$(comm -23 <(keys "$file" | sort -u) <(keys "$template" | sort -u))"
  dups="$(keys "$file" | sort | uniq -d)"
  [ -z "$extra" ] || echo "WARN extra keys in $file: $(echo $extra)" >&2
  [ -z "$dups" ] || echo "WARN duplicated keys in $file: $(echo $dups)" >&2
  if [ -n "$missing" ]; then
    echo "ERROR missing keys in $file: $(echo $missing)" >&2
    return 1
  fi
  echo "keys OK: $file matches $template"
}

check || exit 1
if [ "$mode" = check ]; then exit 0; fi

# '|' is safe as sed delimiter: base64 and hex never contain it.
# No `sed -i`: its syntax differs between GNU (Linux) and BSD (macOS).
put() {
  has_key "$1" || { echo "Key not in $file: $1" >&2; exit 1; }
  local tmp
  tmp="$(mktemp)"
  sed "s|^$1=.*|$1=$2|" "$file" > "$tmp"
  cat "$tmp" > "$file"
  rm -f "$tmp"
}

# set_secret KEY VALUE [keep]  -> rotate overwrites unless "keep"; fill only if empty
set_secret() {
  if [ "$mode" = rotate ] && [ "${3:-}" != keep ]; then
    put "$1" "$2"; echo "rotated: $1"
    case "$1" in DB_*) db_changed=1 ;; esac
  elif [ -z "$(current "$1")" ]; then
    put "$1" "$2"; echo "generated: $1"
    case "$1" in DB_*) db_changed=1 ;; esac
  fi
}

# Hex avoids characters that break connection URLs.
for key in DB_SUPERUSER_PASSWORD DB_MIGRATOR_PASSWORD DB_READONLY_PASSWORD \
           REDIS_PASSWORD METRICS_PASSWORD GRAFANA_ADMIN_PASSWORD \
           BOOTSTRAP_ADMIN_PASSWORD STUVVION_ALERTMANAGER_SECRET; do
  set_secret "$key" "$(openssl rand -hex 32)"
done

# DB_PASSWORD and DB_APP_PASSWORD belong to the same role and must match.
app="$(current DB_APP_PASSWORD)"
db="$(current DB_PASSWORD)"
if [ "$mode" = rotate ]; then
  shared="$(openssl rand -hex 32)"
else
  if [ -n "$app" ] && [ -n "$db" ] && [ "$app" != "$db" ]; then
    echo "DB_PASSWORD and DB_APP_PASSWORD differ; fix them manually" >&2
    exit 1
  fi
  shared="${app:-${db:-$(openssl rand -hex 32)}}"
fi
set_secret DB_APP_PASSWORD "$shared"
set_secret DB_PASSWORD "$shared"

mfa_keep=""
if [ "$rotate_mfa" -eq 0 ]; then mfa_keep="keep"; fi
set_secret ADMIN_MFA_ENCRYPTION_KEY "$(openssl rand -base64 32)" "$mfa_keep"

# genpkey emits PKCS8; strip the PEM header/footer and join into one line.
jwt="$(openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 2>/dev/null | grep -v '^-----' | tr -d '\n')"
set_secret ADMIN_JWT_PRIVATE_KEY "$jwt"

if [ "$mode" = rotate ]; then
  for key in SMTP_PASSWORD RESEND_API_KEY STRIPE_SECRET_KEY STRIPE_WEBHOOK_SECRET NUVEI_SECRET_KEY; do
    [ -z "$(current "$key")" ] || echo "MANUAL: rotate $key at the provider and paste the new value"
  done
fi

chmod 600 "$file"
echo "Done: $file"

# DB role passwords only take effect at volume init: push them to the running database.
if [ "$db_changed" -eq 1 ]; then
  app_env="$(current APP_ENV)"; app_env="${app_env:-dev}"
  if [ "$sync_db" -eq 1 ] && [ "$file" = ".env" ] && [ -x ops/db-sync.sh ]; then
    ./ops/db-sync.sh "$app_env" sync \
      || echo "MANUAL: run ./ops/db-sync.sh $app_env sync once postgres is up" >&2
  else
    echo "MANUAL: run ./ops/db-sync.sh $app_env sync once postgres is up" >&2
  fi
fi