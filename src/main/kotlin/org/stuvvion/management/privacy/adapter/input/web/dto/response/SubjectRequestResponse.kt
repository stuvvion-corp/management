package org.stuvvion.management.privacy.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class SubjectRequestResponse(
    val id: UUID, val type: String, val status: String, val subjectContact: String, val organizationId: UUID?, val description: String,
    val receivedAt: Instant, val dueAt: Instant, val overdue: Boolean, val completedAt: Instant?, val resolution: String?, val handledBy: String?,
)
