package org.stuvvion.management.incidents.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.incidents.application.port.output.IncidentReader
import org.stuvvion.management.incidents.application.port.output.IncidentRepository
import org.stuvvion.management.incidents.application.query.ListIncidentsQuery
import org.stuvvion.management.incidents.domain.model.Incident
import org.stuvvion.management.incidents.domain.model.IncidentEvent
import org.stuvvion.management.incidents.domain.model.IncidentEventType
import org.stuvvion.management.incidents.domain.model.IncidentSource
import org.stuvvion.management.incidents.domain.model.IncidentStatus
import org.stuvvion.management.incidents.domain.model.Severity

class R2dbcIncidentRepository(private val db: DatabaseClient) : IncidentRepository, IncidentReader {

    override suspend fun insert(incident: Incident): Boolean {
        var spec = db.sql(INSERT)
            .bind("id", incident.id).bind("title", incident.title).bind("sev", incident.severity.level).bind("status", incident.status.name)
            .bind("source", incident.source.name).bind("by", incident.createdBy).bind("cat", incident.createdAt.atOffset(ZoneOffset.UTC))
        spec = incident.description?.let { spec.bind("desc", it) } ?: spec.bindNull("desc", String::class.java)
        spec = incident.appKey?.let { spec.bind("app", it) } ?: spec.bindNull("app", String::class.java)
        spec = incident.organizationId?.let { spec.bind("org", it) } ?: spec.bindNull("org", UUID::class.java)
        spec = incident.fingerprint?.let { spec.bind("fp", it) } ?: spec.bindNull("fp", String::class.java)
        return spec.fetch().awaitRowsUpdated() > 0
    }

    override suspend fun findById(id: UUID): Incident? =
        db.sql("$SELECT WHERE id = :id").bind("id", id).map { row, _ -> row.toIncident() }.awaitOneOrNull()

    override suspend fun findOpenByFingerprint(fingerprint: String): Incident? =
        db.sql("$SELECT WHERE fingerprint = :fp AND status NOT IN ('RESOLVED','CLOSED')").bind("fp", fingerprint)
            .map { row, _ -> row.toIncident() }.awaitOneOrNull()

    override suspend fun update(incident: Incident, expectedVersion: Long): Incident? {
        var spec = db.sql(UPDATE)
            .bind("id", incident.id).bind("status", incident.status.name).bind("uat", incident.updatedAt.atOffset(ZoneOffset.UTC)).bind("expected", expectedVersion)
        spec = incident.assignedTo?.let { spec.bind("assignee", it) } ?: spec.bindNull("assignee", String::class.java)
        spec = incident.acknowledgedAt?.let { spec.bind("ack", it.atOffset(ZoneOffset.UTC)) } ?: spec.bindNull("ack", OffsetDateTime::class.java)
        spec = incident.resolvedAt?.let { spec.bind("res", it.atOffset(ZoneOffset.UTC)) } ?: spec.bindNull("res", OffsetDateTime::class.java)
        return spec.map { row, _ -> row.toIncident() }.awaitOneOrNull()
    }

    override suspend fun appendEvent(event: IncidentEvent) {
        var spec = db.sql(INSERT_EVENT)
            .bind("id", event.id).bind("iid", event.incidentId).bind("type", event.type.name).bind("author", event.author)
            .bind("cat", event.createdAt.atOffset(ZoneOffset.UTC))
        spec = event.body?.let { spec.bind("body", it) } ?: spec.bindNull("body", String::class.java)
        spec = event.fromStatus?.let { spec.bind("from", it.name) } ?: spec.bindNull("from", String::class.java)
        spec = event.toStatus?.let { spec.bind("to", it.name) } ?: spec.bindNull("to", String::class.java)
        spec.fetch().awaitRowsUpdated()
    }

    override suspend fun events(incidentId: UUID, limit: Int): List<IncidentEvent> =
        db.sql("SELECT id, incident_id, type, author, body, from_status, to_status, created_at FROM incidents.incident_event " +
            "WHERE incident_id = :iid ORDER BY created_at, id LIMIT :limit")
            .bind("iid", incidentId).bind("limit", limit).map { row, _ -> row.toEvent() }.flow().toList()

    override suspend fun list(query: ListIncidentsQuery): List<Incident> {
        val where = mutableListOf<String>()
        if (query.status != null) where += "status = :status"
        if (query.assignedTo != null) where += "assigned_to = :assignee"
        if (query.cursor != null) where += "(created_at, id) < (:at, :cid)"
        val sql = SELECT + (if (where.isEmpty()) "" else " WHERE " + where.joinToString(" AND ")) + " ORDER BY created_at DESC, id DESC LIMIT :limit"
        var spec = db.sql(sql)
        query.status?.let { spec = spec.bind("status", it.name) }
        query.assignedTo?.let { spec = spec.bind("assignee", it) }
        query.cursor?.let { spec = spec.bind("at", it.createdAt.atOffset(ZoneOffset.UTC)).bind("cid", it.id) }
        return spec.bind("limit", query.limit).map { row, _ -> row.toIncident() }.flow().toList()
    }

    private fun Readable.toIncident() = Incident(
        id = get("id", UUID::class.java)!!,
        title = get("title", String::class.java)!!,
        description = get("description", String::class.java),
        severity = Severity.ofLevel(get("severity", Int::class.javaObjectType)!!),
        status = IncidentStatus.valueOf(get("status", String::class.java)!!),
        appKey = get("app_key", String::class.java),
        organizationId = get("organization_id", UUID::class.java),
        source = IncidentSource.valueOf(get("source", String::class.java)!!),
        fingerprint = get("fingerprint", String::class.java),
        assignedTo = get("assigned_to", String::class.java),
        createdBy = get("created_by", String::class.java)!!,
        createdAt = get("created_at", OffsetDateTime::class.java)!!.toInstant(),
        updatedAt = get("updated_at", OffsetDateTime::class.java)!!.toInstant(),
        acknowledgedAt = get("acknowledged_at", OffsetDateTime::class.java)?.toInstant(),
        resolvedAt = get("resolved_at", OffsetDateTime::class.java)?.toInstant(),
        version = get("version", Long::class.javaObjectType)!!,
    )

    private fun Readable.toEvent() = IncidentEvent(
        id = get("id", UUID::class.java)!!,
        incidentId = get("incident_id", UUID::class.java)!!,
        type = IncidentEventType.valueOf(get("type", String::class.java)!!),
        author = get("author", String::class.java)!!,
        body = get("body", String::class.java),
        fromStatus = get("from_status", String::class.java)?.let { IncidentStatus.valueOf(it) },
        toStatus = get("to_status", String::class.java)?.let { IncidentStatus.valueOf(it) },
        createdAt = get("created_at", OffsetDateTime::class.java)!!.toInstant(),
    )

    private companion object {
        const val COLUMNS = "id, title, description, severity, status, app_key, organization_id, source, fingerprint, assigned_to, created_by, " +
            "created_at, updated_at, acknowledged_at, resolved_at, version"
        const val SELECT = "SELECT $COLUMNS FROM incidents.incident"
        const val INSERT = "INSERT INTO incidents.incident (id, title, description, severity, status, app_key, organization_id, source, fingerprint, " +
            "created_by, created_at, updated_at, version) VALUES (:id, :title, :desc, CAST(:sev AS smallint), :status, :app, :org, :source, :fp, :by, :cat, :cat, 0) " +
            "ON CONFLICT (fingerprint) WHERE fingerprint IS NOT NULL AND status NOT IN ('RESOLVED','CLOSED') DO NOTHING"
        const val UPDATE = "UPDATE incidents.incident SET status = :status, assigned_to = :assignee, acknowledged_at = :ack, resolved_at = :res, " +
            "updated_at = :uat, version = version + 1 WHERE id = :id AND version = :expected RETURNING $COLUMNS"
        const val INSERT_EVENT = "INSERT INTO incidents.incident_event (id, incident_id, type, author, body, from_status, to_status, created_at) " +
            "VALUES (:id, :iid, :type, :author, :body, :from, :to, :cat)"
    }
}
