-- Instalaciones SIN Docker: ejecutar UNA vez como superusuario con psql -v migrator_password=.. -v app_password=.. -v readonly_password=.. (con Docker lo hace ops/postgres/init/01-roles.sh).
-- management_migrator: dueño del esquema, solo lo usa Flyway.  management_app: runtime con mínimo privilegio.
CREATE ROLE management_migrator LOGIN PASSWORD :'migrator_password';
CREATE ROLE management_app      LOGIN PASSWORD :'app_password';
GRANT CONNECT ON DATABASE management TO management_migrator, management_app;
GRANT CREATE ON DATABASE management TO management_migrator;

-- Los permisos sobre tablas los aplica automáticamente el callback Flyway afterMigrate__grants.sql.

-- Límites de consulta: evita consultas desbocadas aun si algún día se escribe una mala.
ALTER ROLE management_app SET statement_timeout = '5s';
ALTER ROLE management_app SET idle_in_transaction_session_timeout = '10s';
ALTER ROLE management_app SET lock_timeout = '3s';
-- Solo lectura para observabilidad / soporte (postgres-exporter, consultas ad hoc). Sin escritura.
CREATE ROLE management_readonly LOGIN PASSWORD :'readonly_password';
GRANT pg_monitor TO management_readonly;
GRANT CONNECT ON DATABASE management TO management_readonly;
ALTER ROLE management_readonly SET statement_timeout = '30s';