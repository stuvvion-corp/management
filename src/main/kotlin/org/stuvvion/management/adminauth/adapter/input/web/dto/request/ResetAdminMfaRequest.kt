package org.stuvvion.management.adminauth.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size

data class ResetAdminMfaRequest(@field:NotBlank @field:Size(min = 5, max = 300) val reason: String, val approvalId: java.util.UUID?)
