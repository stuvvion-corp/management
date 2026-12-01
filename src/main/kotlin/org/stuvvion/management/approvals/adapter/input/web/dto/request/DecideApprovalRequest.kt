package org.stuvvion.management.approvals.adapter.input.web.dto.request

import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size

data class DecideApprovalRequest(
    @field:Size(max = 500) val note: String?,
    @field:NotNull val expectedVersion: Long?,
)
