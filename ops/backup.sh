#!/usr/bin/env bash
set -euo pipefail
cd /opt/management
# Evita ejecuciones solapadas (un dump lento + el siguiente cron)
exec 9>/opt/management/backups/.backup.lock
flock -n 9 || { echo "backup ya en curso" >&2; exit 0; }
# .backup.env (600): BACKUP_PUBLIC_KEY=age1...  RCLONE_DEST=r2:BUCKET/management  HC_URL=https://hc-ping.com/UUID
source ./.backup.env
: "${BACKUP_PUBLIC_KEY:?}" "${RCLONE_DEST:?}" "${HC_URL:?}"
C="docker compose -f docker-compose.prod.yml -f docker-compose.oci.yml --env-file .env"
TS=$(date -u +%Y%m%dT%H%M%SZ); H=$(date -u +%H); DOW=$(date -u +%u); DOM=$(date -u +%d)
F="backups/management-$TS.dump"
umask 077

$C exec -T postgres pg_dump -U postgres -Fc --no-owner management > "$F"
$C exec -T postgres pg_restore --list < "$F" > /dev/null   # valida el dump antes de cifrarlo y subirlo
age -r "$BACKUP_PUBLIC_KEY" -o "$F.age" "$F" && rm -f "$F"
rclone copyto "$F.age" "$RCLONE_DEST/intraday/$(basename "$F.age")"

if [ "$H" = "02" ]; then
  rclone copyto "$F.age" "$RCLONE_DEST/daily/$(basename "$F.age")"
  if [ "$DOW" = "7" ]; then rclone copyto "$F.age" "$RCLONE_DEST/weekly/$(basename "$F.age")"; fi
  if [ "$DOM" = "01" ]; then rclone copyto "$F.age" "$RCLONE_DEST/monthly/$(basename "$F.age")"; fi
  # .env (incluye ADMIN_JWT_PRIVATE_KEY y ADMIN_MFA_ENCRYPTION_KEY), cifrado
  tar -C /opt/management -cf - .env | age -r "$BACKUP_PUBLIC_KEY" | rclone rcat "$RCLONE_DEST/secrets/env-$TS.tar.age"
fi

find backups -name '*.age' -mtime +3 -delete
curl -fsS -m 10 --retry 3 "$HC_URL" > /dev/null