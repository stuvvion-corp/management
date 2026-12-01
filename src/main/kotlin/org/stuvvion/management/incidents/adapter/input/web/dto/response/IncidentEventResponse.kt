package org.stuvvion.management.incidents.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class IncidentEventResponse(
    val id: UUID,
    val type: String,
    val author: String,
    val body: String?,
    val fromStatus: String?,
    val toStatus: String?,
    val createdAt: Instant,
)
