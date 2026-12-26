package org.stuvvion.management.serviceauth.adapter.input.web.dto.request

import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size

data class UpdateServiceAccountRequest(
    @field:Size(max = 200) val description: String = "",
    @field:NotEmpty val scopes: Set<String> = emptySet(),
    val appKey: String? = null,
)
