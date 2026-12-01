package org.stuvvion.management.tenantauth.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class RegisterTenantRequest(
    @field:NotBlank @field:Size(min = 2, max = 120) val organizationName: String,
    @field:NotBlank @field:Size(max = 120) val displayName: String,
    @field:NotBlank @field:Size(max = 254) val email: String,
    @field:NotBlank @field:Size(max = 128) val password: String,
    val acceptTerms: Boolean,
)
