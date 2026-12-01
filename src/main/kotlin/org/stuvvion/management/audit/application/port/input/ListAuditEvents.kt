package org.stuvvion.management.audit.application.port.input

import java.util.UUID
import org.stuvvion.management.audit.application.result.AuditPage
import org.stuvvion.management.audit.domain.model.AuditCursor

interface ListAuditEvents {
    suspend fun list(organizationId: UUID?, cursor: AuditCursor?, limit: Int): AuditPage
}
