package org.stuvvion.management.plans.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class PlanVersionResponse(
    val id: UUID,
    val planId: UUID,
    val number: Int,
    val status: String,
    val price: PriceResponse,
    val grants: List<GrantResponse>,
    val createdBy: String,
    val createdAt: Instant,
    val modifiedBy: String,
    val updatedAt: Instant,
    val approvedBy: String?,
    val approvedAt: Instant?,
    val publishedAt: Instant?,
    val retiredAt: Instant?,
    val version: Long,
)