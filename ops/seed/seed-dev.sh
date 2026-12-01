#!/usr/bin/env bash
# Siembra planes + organización demo + usuario OWNER + suscripción a StuvGraph en la BD de Management (desarrollo / primera puesta en marcha).
#
#   DATABASE_URL=postgresql://user:pass@host:5432/management \
#   SEED_OWNER_EMAIL=owner@tu-empresa.com SEED_OWNER_PASSWORD='una-clave-larga-de-12+' ops/seed/seed-dev.sh
#
# La contraseña se hashea con bcrypt (coste 12) en el momento; no se guarda en ningún archivo ni se imprime.
# Requiere: psql y (php | python3 con 'bcrypt' | htpasswd).
set -euo pipefail
cd "$(dirname "$0")"

: "${DATABASE_URL:?Define DATABASE_URL (conexión PostgreSQL con permisos de escritura)}"
: "${SEED_OWNER_EMAIL:?Define SEED_OWNER_EMAIL}"
: "${SEED_OWNER_PASSWORD:?Define SEED_OWNER_PASSWORD}"
ORG_SLUG="${SEED_ORG_SLUG:-demo}"
ORG_NAME="${SEED_ORG_NAME:-STUVVION Demo}"

if [ "${#SEED_OWNER_PASSWORD}" -lt 12 ]; then echo "SEED_OWNER_PASSWORD debe tener al menos 12 caracteres" >&2; exit 1; fi

if command -v php >/dev/null 2>&1; then
  HASH="$(SEED_PW="$SEED_OWNER_PASSWORD" php -r 'echo password_hash(getenv("SEED_PW"), PASSWORD_BCRYPT, ["cost" => 12]);')"
elif python3 -c 'import bcrypt' >/dev/null 2>&1; then
  HASH="$(SEED_PW="$SEED_OWNER_PASSWORD" python3 -c 'import bcrypt,os;print(bcrypt.hashpw(os.environ["SEED_PW"].encode(),bcrypt.gensalt(12)).decode())')"
elif command -v htpasswd >/dev/null 2>&1; then
  HASH="$(htpasswd -bnBC 12 "" "$SEED_OWNER_PASSWORD" | tr -d ':\n' | sed 's/^\$2y/$2y/')"
else
  echo "Necesito php, python3+bcrypt o htpasswd para generar el hash bcrypt" >&2; exit 1
fi

psql "$DATABASE_URL" -v ON_ERROR_STOP=1 \
  -v owner_email="$SEED_OWNER_EMAIL" -v owner_hash="$HASH" -v org_slug="$ORG_SLUG" -v org_name="$ORG_NAME" \
  -f dev-seed.sql

echo "Listo. Entra al panel de clientes (POST /api/v1/tenant/auth/login) con $SEED_OWNER_EMAIL; la organización '$ORG_SLUG' ya tiene StuvGraph (plan free)."
