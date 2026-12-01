package org.stuvvion.management.tenantauth.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class TenantResetPasswordRequest(@field:NotBlank @field:Size(max = 200) val token: String, @field:NotBlank @field:Size(max = 128) val newPassword: String)
