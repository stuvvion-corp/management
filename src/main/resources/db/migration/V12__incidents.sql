-- Gestión de incidentes. La línea de tiempo (incident_event) es solo-inserción (trigger + permisos).
CREATE SCHEMA incidents;

CREATE TABLE incidents.incident (
    id               uuid        PRIMARY KEY,
    title            text        NOT NULL,
    description      text,
    severity         smallint    NOT NULL,
    status           text        NOT NULL,
    app_key          text,
    organization_id  uuid,
    source           text        NOT NULL,
    fingerprint      text,                                  -- huella de Alertmanager: evita incidentes duplicados por la misma alerta
    assigned_to      text,
    created_by       text        NOT NULL,
    created_at       timestamptz NOT NULL,
    updated_at       timestamptz NOT NULL,
    acknowledged_at  timestamptz,
    resolved_at      timestamptz,
    version          bigint      NOT NULL DEFAULT 0,
    CONSTRAINT incident_severity CHECK (severity BETWEEN 1 AND 4),
    CONSTRAINT incident_status CHECK (status IN ('OPEN','ACK','INVESTIGATING','MITIGATED','RESOLVED','CLOSED')),
    CONSTRAINT incident_source CHECK (source IN ('MANUAL','ALERTMANAGER')),
    CONSTRAINT incident_title CHECK (char_length(title) BETWEEN 3 AND 200)
);
CREATE UNIQUE INDEX incident_open_fingerprint_uq ON incidents.incident (fingerprint)
    WHERE fingerprint IS NOT NULL AND status NOT IN ('RESOLVED','CLOSED');
CREATE INDEX incident_list_idx ON incidents.incident (created_at DESC, id DESC);
CREATE INDEX incident_status_idx ON incidents.incident (status, created_at DESC, id DESC);
CREATE INDEX incident_assignee_idx ON incidents.incident (assigned_to, created_at DESC, id DESC) WHERE assigned_to IS NOT NULL;

CREATE TABLE incidents.incident_event (
    id           uuid        PRIMARY KEY,
    incident_id  uuid        NOT NULL REFERENCES incidents.incident (id),
    type         text        NOT NULL,
    author       text        NOT NULL,
    body         text,
    from_status  text,
    to_status    text,
    created_at   timestamptz NOT NULL,
    CONSTRAINT incident_event_type CHECK (type IN ('CREATED','ASSIGNED','STATUS_CHANGED','COMMENT','ALERT_REPEAT','ALERT_RESOLVED'))
);
CREATE INDEX incident_event_idx ON incidents.incident_event (incident_id, created_at, id);

CREATE FUNCTION incidents.forbid_event_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'incident_event is append-only';
END
$$;
CREATE TRIGGER incident_event_append_only BEFORE UPDATE OR DELETE ON incidents.incident_event
    FOR EACH ROW EXECUTE FUNCTION incidents.forbid_event_change();
