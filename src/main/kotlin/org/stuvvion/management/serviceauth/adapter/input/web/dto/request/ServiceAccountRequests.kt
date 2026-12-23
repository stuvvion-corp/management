package org.stuvvion.management.serviceauth.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size
import java.util.UUID

data class CreateServiceAccountRequest(
    @field:NotBlank @field:Size(min = 3, max = 63) val clientId: String,
    @field:Size(max = 200) val description: String = "",
    @field:NotEmpty @field:Size(max = 40) val scopes: Set<@Size(max = 80) String>,
    @field:Size(max = 60) val appKey: String? = null,
)

data class RotateServiceAccountRequest(val graceSeconds: Long = 3600)

data class OrganizationTokenRequest(val organizationId: UUID)
