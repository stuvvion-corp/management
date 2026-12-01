package org.stuvvion.management.audit.application.port.output

import java.util.UUID
import org.stuvvion.management.audit.domain.model.AuditCursor
import org.stuvvion.management.audit.domain.model.AuditEvent

interface AuditEventStore {
    suspend fun append(event: AuditEvent)
    suspend fun page(organizationId: UUID?, after: AuditCursor?, limit: Int): List<AuditEvent>
}
