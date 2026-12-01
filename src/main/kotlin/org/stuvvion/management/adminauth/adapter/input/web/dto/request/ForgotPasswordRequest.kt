package org.stuvvion.management.adminauth.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size

data class ForgotPasswordRequest(@field:NotBlank @field:Size(max = 254) val email: String)
