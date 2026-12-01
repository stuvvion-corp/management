package org.stuvvion.management.audit.application.service

import java.time.Clock
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.audit.application.port.input.ListAuditEvents
import org.stuvvion.management.audit.application.port.output.AuditEventStore
import org.stuvvion.management.audit.application.result.AuditPage
import org.stuvvion.management.audit.application.support.MetadataJson
import org.stuvvion.management.audit.domain.model.AuditCursor
import org.stuvvion.management.audit.domain.model.AuditEvent
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.util.Uuid7

class AuditService(
    private val store: AuditEventStore,
    private val clock: Clock,
) : AuditRecorder, ListAuditEvents {

    override suspend fun record(record: AuditRecord) {
        if (record.action.isBlank() || record.action.length > 100) {
            throw InvalidInputException("invalid audit action")
        }
        val now = clock.instant().truncatedTo(ChronoUnit.MICROS)
        store.append(
            AuditEvent(
                id = Uuid7.next(now),
                occurredAt = now,
                actorId = record.actor.id,
                actorType = record.actor.type,
                action = record.action,
                targetType = record.targetType,
                targetId = record.targetId,
                organizationId = record.organizationId,
                outcome = record.outcome,
                correlationId = record.correlationId?.take(64),
                metadataJson = MetadataJson.of(record.metadata),
            ),
        )
    }

    override suspend fun list(organizationId: UUID?, cursor: AuditCursor?, limit: Int): AuditPage {
        val size = limit.coerceIn(1, MAX_PAGE)
        val rows = store.page(organizationId, cursor, size + 1)
        val items = rows.take(size)
        val next = if (rows.size > size) items.last().let { AuditCursor(it.occurredAt, it.id) } else null
        return AuditPage(items, next)
    }

    private companion object {
        const val MAX_PAGE = 100
    }
}