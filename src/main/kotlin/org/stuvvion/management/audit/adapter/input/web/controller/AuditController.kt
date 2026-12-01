package org.stuvvion.management.audit.adapter.input.web.controller

import java.util.UUID
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.audit.adapter.input.web.dto.response.AuditEventResponse
import org.stuvvion.management.audit.adapter.input.web.dto.response.AuditPageResponse
import org.stuvvion.management.audit.application.port.input.ListAuditEvents
import org.stuvvion.management.audit.domain.model.AuditCursor
import org.stuvvion.management.shared.adapter.input.web.CursorCodec

@RestController
@RequestMapping("/api/v1/audit-events")
class AuditController(private val listAuditEvents: ListAuditEvents) {
    @GetMapping
    suspend fun list(
        @RequestParam(required = false) organizationId: UUID?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "50") limit: Int,
    ): AuditPageResponse {
        val decoded = cursor?.let { CursorCodec.decode(it) }?.let { AuditCursor(it.first, it.second) }
        val page = listAuditEvents.list(organizationId, decoded, limit)
        return AuditPageResponse(
            page.items.map {
                AuditEventResponse(
                    it.id, it.occurredAt, it.actorId, it.actorType.name, it.action, it.targetType,
                    it.targetId, it.organizationId, it.outcome.name, it.correlationId,
                )
            },
            page.next?.let { CursorCodec.encode(it.occurredAt, it.id) },
        )
    }
}