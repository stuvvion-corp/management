package org.stuvvion.management.audit.application.result

import org.stuvvion.management.audit.domain.model.AuditCursor
import org.stuvvion.management.audit.domain.model.AuditEvent

data class AuditPage(
    val items: List<AuditEvent>,
    val next: AuditCursor?
)