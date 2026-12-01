package org.stuvvion.management.adminauth.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size

data class ResetPasswordRequest(@field:NotBlank @field:Size(max = 200) val token: String, @field:NotBlank @field:Size(max = 128) val newPassword: String)
