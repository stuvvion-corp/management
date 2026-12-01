package org.stuvvion.management.incidents.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class IncidentResponse(
    val id: UUID,
    val title: String,
    val description: String?,
    val severity: String,
    val status: String,
    val appKey: String?,
    val organizationId: UUID?,
    val source: String,
    val assignedTo: String?,
    val createdBy: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    val acknowledgedAt: Instant?,
    val resolvedAt: Instant?,
    val version: Long,
)
