package org.stuvvion.management.privacy.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class BreachResponse(
    val id: UUID, val title: String, val description: String, val severity: String, val status: String, val detectedAt: Instant,
    val dataCategories: List<String>, val affectedSubjectsEstimate: Int?, val authorityNotificationDueAt: Instant, val authorityDeadlineMissed: Boolean,
    val authorityNotifiedAt: Instant?, val subjectsNotifiedAt: Instant?, val containment: String?, val rootCause: String?, val reportedBy: String,
)
