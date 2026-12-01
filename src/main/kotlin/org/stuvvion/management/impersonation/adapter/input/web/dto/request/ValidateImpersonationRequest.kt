package org.stuvvion.management.impersonation.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class ValidateImpersonationRequest(@field:NotBlank @field:Size(max = 100) val token: String?)
