package org.stuvvion.management.privacy.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class ProcessingActivityResponse(
    val id: UUID, val name: String, val purpose: String, val legalBasis: String, val dataCategories: List<String>, val dataSubjects: List<String>,
    val recipients: List<String>, val processors: List<String>, val retentionPeriod: String, val internationalTransfers: String?,
    val securityMeasures: List<String>, val owner: String, val active: Boolean, val updatedAt: Instant,
)
