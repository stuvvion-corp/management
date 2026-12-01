package org.stuvvion.management.integrations.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class InstallEventResponse(
    val id: UUID,
    val installId: UUID,
    val organizationId: UUID,
    val integrationKey: String,
    val type: String,
    val createdAt: Instant,
)
