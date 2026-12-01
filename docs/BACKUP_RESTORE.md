# Backup and restore (PostgreSQL)

A backup that has never been restored is not a backup. Run the **restore drill below before go-live and every quarter**, and record the result in `PRODUCTION_READINESS.md` item 15.

## Targets
| Item | Target |
|---|---|
| RPO (maximum data loss) | ≤ 15 minutes (continuous WAL archiving) or ≤ 24 h with nightly dumps only |
| RTO (time to restore service) | ≤ 2 hours |
| Retention | 14 daily + 8 weekly + 6 monthly, stored in a **different** account/region than the database |

## What is backed up
- PostgreSQL (all schemas: `adminauth`, `tenantauth`, `serviceauth`, billing, audit…). This is the only stateful store that cannot be rebuilt.
- Secrets live in the secret manager, not in the database: keep **`ADMIN_JWT_PRIVATE_KEY` and the tenant/service signing keys** backed up separately; without them every issued token is invalid after a restore.
- Redis holds cache and rate limits only (rebuildable).

## Nightly logical dump (minimum)
```bash
# run from a host with network access to the database; credentials come from the environment, never the command line
PGPASSWORD="$DB_SUPERUSER_PASSWORD" pg_dump --host "$DB_HOST" --username "$DB_SUPERUSER" --format=custom --no-owner \
  --file "management-$(date -u +%Y%m%dT%H%M%SZ).dump" "$DB_NAME"
# encrypt before upload, then copy to the off-site bucket
age -r "$BACKUP_PUBLIC_KEY" -o management.dump.age management-*.dump
```
For the 15-minute RPO enable WAL archiving (`archive_mode=on`, `archive_command` to the bucket) or use the managed point-in-time recovery of the database provider.

## Restore drill (staging, never over production)
1. Create an empty PostgreSQL instance of the same major version and the roles from `ops/db-roles.sql`.
2. `age -d -i "$BACKUP_PRIVATE_KEY_FILE" management.dump.age > management.dump`
3. `pg_restore --host <staging> --username <superuser> --dbname <db> --no-owner --jobs 4 management.dump`
4. Start Management against it. Flyway must report **no pending or failed migrations** (`/actuator/health` is UP).
5. Smoke test: admin login, customer login, `POST /api/v1/oauth/token`, list invoices of a known organization, verify the audit trail is intact.
6. Write down the measured time (that is your real RTO) and any step that needed manual work; fix the runbook.

## Disaster scenarios
| Scenario | Action |
|---|---|
| Accidental data deletion | Point-in-time restore into a side instance, export the missing rows, re-insert (never restore over production blindly). |
| Database lost | Restore the latest dump/PITR into a new instance, point `DB_HOST` to it, restart. Payments in flight are reconciled by the reconciliation job (`/api/v1/platform/billing/reconciliation`). |
| Signing key lost | Generate new keys; all sessions end and users sign in again; service accounts keep working (secrets are hashed in the database). |
| Signing key leaked | Rotate immediately (new `kid`), revoke sessions (`logout-others`/disable accounts), rotate every service-account secret. |
