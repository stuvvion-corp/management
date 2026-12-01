package org.stuvvion.management.organizations.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class CreateOrganizationRequest(
    @field:NotBlank @field:Size(max = 63) val slug: String,
    @field:NotBlank @field:Size(max = 200) val name: String,
)