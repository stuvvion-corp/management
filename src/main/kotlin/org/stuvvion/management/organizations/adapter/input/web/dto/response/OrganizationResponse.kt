package org.stuvvion.management.organizations.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.organizations.domain.model.OrganizationStatus

data class OrganizationResponse(
    val id: UUID,
    val slug: String,
    val name: String,
    val status: OrganizationStatus,
    val createdAt: Instant,
    val updatedAt: Instant,
    val version: Long,
)