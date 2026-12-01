#!/usr/bin/env bash
# Fills the empty secrets of an env file. Existing values are never overwritten.
# Usage: ./fill-secrets.sh [env-file]   (default: .env)
set -euo pipefail
umask 077

file="${1:-.env}"
[ -f "$file" ] || { echo "File not found: $file" >&2; exit 1; }
command -v openssl >/dev/null || { echo "openssl is required" >&2; exit 1; }

current() { sed -n "s/^$1=//p" "$file" | head -n1; }

# '|' is safe as sed delimiter: base64 and hex never contain it.
# No `sed -i`: its syntax differs between GNU (Linux) and BSD (macOS).
put() {
  local tmp
  tmp="$(mktemp)"
  sed "s|^$1=.*|$1=$2|" "$file" > "$tmp"
  cat "$tmp" > "$file"
  rm -f "$tmp"
}

fill() {
  if [ -z "$(current "$1")" ]; then
    put "$1" "$2"
    echo "generated: $1"
  fi
}

# Hex avoids characters that break connection URLs.
for key in DB_SUPERUSER_PASSWORD DB_MIGRATOR_PASSWORD DB_READONLY_PASSWORD \
           REDIS_PASSWORD METRICS_PASSWORD GRAFANA_ADMIN_PASSWORD \
           BOOTSTRAP_ADMIN_PASSWORD; do
  value="$(openssl rand -hex 32)"
  fill "$key" "$value"
done

# DB_PASSWORD and DB_APP_PASSWORD belong to the same role and must match.
app="$(current DB_APP_PASSWORD)"
db="$(current DB_PASSWORD)"
if [ -n "$app" ] && [ -n "$db" ] && [ "$app" != "$db" ]; then
  echo "DB_PASSWORD and DB_APP_PASSWORD differ; fix them manually" >&2
  exit 1
fi
shared="${app:-${db:-$(openssl rand -hex 32)}}"
fill DB_APP_PASSWORD "$shared"
fill DB_PASSWORD "$shared"

mfa="$(openssl rand -base64 32)"
fill ADMIN_MFA_ENCRYPTION_KEY "$mfa"

# genpkey emits PKCS8; strip the PEM header/footer and join into one line.
jwt="$(openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 2>/dev/null | grep -v '^-----' | tr -d '\n')"
fill ADMIN_JWT_PRIVATE_KEY "$jwt"

chmod 600 "$file"
echo "Done: $file"