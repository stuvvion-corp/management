package org.stuvvion.management.impersonation.adapter.input.web.dto.request

import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import java.util.UUID

data class StartImpersonationRequest(
    @field:NotBlank @field:Size(max = 200) val targetUserId: String?,
    @field:NotNull val organizationId: UUID?,
    @field:NotBlank @field:Pattern(regexp = "^[a-z][a-z0-9-]{1,39}$") val appKey: String?,
    @field:NotBlank @field:Size(min = 10, max = 500) val reason: String?,
    @field:Min(1) @field:Max(30) val durationMinutes: Long?,
    val approvalId: UUID?,
)
