package org.stuvvion.management.audit.adapter.output.persistence

import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.application.port.output.AuditEventStore
import org.stuvvion.management.audit.domain.model.AuditCursor
import org.stuvvion.management.audit.domain.model.AuditEvent
import org.stuvvion.management.shared.domain.model.ActorType

class R2dbcAuditEventStore(private val db: DatabaseClient) : AuditEventStore {

    override suspend fun append(event: AuditEvent) {
        var spec = db.sql(INSERT)
            .bind("id", event.id)
            .bind("occurredAt", event.occurredAt.atOffset(ZoneOffset.UTC))
            .bind("actorId", event.actorId)
            .bind("actorType", event.actorType.name)
            .bind("action", event.action)
            .bind("targetType", event.targetType)
            .bind("outcome", event.outcome.name)
            .bind("metadata", event.metadataJson)
        spec = if (event.targetId != null) spec.bind("targetId", event.targetId) else spec.bindNull("targetId", String::class.java)
        spec = if (event.organizationId != null) spec.bind("organizationId", event.organizationId) else spec.bindNull("organizationId", UUID::class.java)
        spec = if (event.correlationId != null) spec.bind("correlationId", event.correlationId) else spec.bindNull("correlationId", String::class.java)
        spec.fetch().awaitRowsUpdated()
    }

    override suspend fun page(organizationId: UUID?, after: AuditCursor?, limit: Int): List<AuditEvent> {
        val spec = when {
            organizationId != null && after != null ->
                db.sql(ORG_AFTER).bind("org", organizationId)
                    .bind("at", after.occurredAt.atOffset(ZoneOffset.UTC)).bind("cid", after.id)
            organizationId != null -> db.sql(ORG_FIRST).bind("org", organizationId)
            after != null ->
                db.sql(ALL_AFTER).bind("at", after.occurredAt.atOffset(ZoneOffset.UTC)).bind("cid", after.id)
            else -> db.sql(ALL_FIRST)
        }
        return spec.bind("limit", limit).map { row, _ ->
            AuditEvent(
                id = row.get("id", UUID::class.java)!!,
                occurredAt = row.get("occurred_at", OffsetDateTime::class.java)!!.toInstant(),
                actorId = row.get("actor_id", String::class.java)!!,
                actorType = ActorType.valueOf(row.get("actor_type", String::class.java)!!),
                action = row.get("action", String::class.java)!!,
                targetType = row.get("target_type", String::class.java)!!,
                targetId = row.get("target_id", String::class.java),
                organizationId = row.get("organization_id", UUID::class.java),
                outcome = AuditOutcome.valueOf(row.get("outcome", String::class.java)!!),
                correlationId = row.get("correlation_id", String::class.java),
                metadataJson = row.get("metadata_text", String::class.java)!!,
            )
        }.flow().toList()
    }

    private companion object {
        const val INSERT =
            "INSERT INTO audit.audit_event (id, occurred_at, actor_id, actor_type, action, target_type, target_id, " +
                    "organization_id, outcome, correlation_id, metadata) " +
                    "VALUES (:id, :occurredAt, :actorId, :actorType, :action, :targetType, :targetId, " +
                    ":organizationId, :outcome, :correlationId, CAST(:metadata AS jsonb))"

        const val COLUMNS =
            "id, occurred_at, actor_id, actor_type, action, target_type, target_id, organization_id, outcome, " +
                    "correlation_id, metadata::text AS metadata_text "

        const val ORG_FIRST = "SELECT " + COLUMNS + "FROM audit.audit_event WHERE organization_id = :org " +
                "ORDER BY occurred_at DESC, id DESC LIMIT :limit"
        const val ORG_AFTER = "SELECT " + COLUMNS + "FROM audit.audit_event WHERE organization_id = :org " +
                "AND (occurred_at, id) < (:at, :cid) ORDER BY occurred_at DESC, id DESC LIMIT :limit"
        const val ALL_FIRST = "SELECT " + COLUMNS + "FROM audit.audit_event " +
                "ORDER BY occurred_at DESC, id DESC LIMIT :limit"
        const val ALL_AFTER = "SELECT " + COLUMNS + "FROM audit.audit_event WHERE (occurred_at, id) < (:at, :cid) " +
                "ORDER BY occurred_at DESC, id DESC LIMIT :limit"
    }
}
