package org.stuvvion.management.usage.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import org.stuvvion.management.usage.domain.model.UsageKind

data class UsageEventRequest(
    @field:NotBlank @field:Size(max = 100) val eventId: String,
    @field:NotNull val organizationId: UUID,
    @field:NotBlank @field:Size(max = 100) val appKey: String,
    @field:NotBlank @field:Size(max = 100) val metric: String,
    val kind: UsageKind = UsageKind.USAGE,
    @field:NotNull val quantity: BigDecimal,
    @field:NotBlank @field:Size(max = 20) val unit: String,
    @field:NotNull val occurredAt: Instant,
    @field:Size(max = 100) val correctsEventId: String? = null,
    @field:Size(max = 64) val correlationId: String? = null,
    val schemaVersion: Int = 1,
)