package org.stuvvion.management.privacy.domain.model

import java.time.Instant
import java.util.UUID

/** Solicitud de un titular. `subjectContact` es el único dato personal: solo para responder; se minimiza y se purga según la política de retención. */
data class DataSubjectRequest(
    val id: UUID,
    val type: RequestType,
    val status: RequestStatus,
    val subjectContact: String,
    val organizationId: UUID?,
    val description: String,
    val receivedAt: Instant,
    val dueAt: Instant,
    val completedAt: Instant?,
    val resolution: String?,
    val handledBy: String?,
    val updatedAt: Instant,
) {
    fun isOverdue(now: Instant): Boolean = !status.terminal && now.isAfter(dueAt)
}
