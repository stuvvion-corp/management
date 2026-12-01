package org.stuvvion.management.tenantauth.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class TenantLoginRequest(@field:NotBlank @field:Size(max = 254) val email: String, @field:NotBlank @field:Size(max = 128) val password: String)
