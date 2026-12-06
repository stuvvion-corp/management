package org.stuvvion.management.approvals.adapter.input.web.dto.request

import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.util.UUID

data class RequestApprovalRequest(
    @field:NotBlank @field:Size(max = 100) val action: String?,
    @field:NotBlank @field:Size(max = 60) val targetType: String?,
    @field:NotBlank @field:Size(max = 200) val targetId: String?,
    val organizationId: UUID?,
    @field:NotBlank @field:Size(min = 10, max = 500) val reason: String?,
    @field:Min(1) @field:Max(1440) val ttlMinutes: Long?,
    /** Super admin only: the request is created already approved (audited as `approval.self_approve`). */
    val selfApprove: Boolean? = null,
)
