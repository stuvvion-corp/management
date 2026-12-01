package org.stuvvion.management.audit.adapter.input.web.dto.response

data class AuditPageResponse(
    val items: List<AuditEventResponse>,
    val nextCursor: String?
)
