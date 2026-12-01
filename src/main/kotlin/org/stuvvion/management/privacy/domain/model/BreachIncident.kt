package org.stuvvion.management.privacy.domain.model

import java.time.Instant
import java.util.UUID

/** Registro de vulneraciones de seguridad de datos personales, con plazo de notificación a la autoridad. */
data class BreachIncident(
    val id: UUID,
    val title: String,
    val description: String,
    val severity: BreachSeverity,
    val status: BreachStatus,
    val detectedAt: Instant,
    val dataCategories: List<String>,
    val affectedSubjectsEstimate: Int?,
    val authorityNotificationDueAt: Instant,
    val authorityNotifiedAt: Instant?,
    val subjectsNotifiedAt: Instant?,
    val containment: String?,
    val rootCause: String?,
    val reportedBy: String,
    val updatedAt: Instant,
) {
    fun authorityDeadlineMissed(now: Instant): Boolean = authorityNotifiedAt == null && status != BreachStatus.CLOSED && now.isAfter(authorityNotificationDueAt)
}
