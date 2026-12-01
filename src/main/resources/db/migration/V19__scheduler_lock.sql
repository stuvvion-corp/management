-- Candado distribuido por arrendamiento para tareas programadas (alta disponibilidad: una sola réplica ejecuta cada ciclo).
CREATE SCHEMA ops;

CREATE TABLE ops.scheduler_lock (
    name         text        PRIMARY KEY,
    owner        text        NOT NULL,
    locked_until timestamptz NOT NULL
);
