package org.stuvvion.management.credentials.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size

/** [expectedVersion]: version shown to the administrator (0 = nothing saved yet). Protects against overwriting someone else's change. */
data class SetCredentialRequest(
    @field:NotEmpty @field:Size(max = 4096) val value: String,
    @field:NotBlank @field:Size(min = 3, max = 500) val reason: String,
    val expectedVersion: Long? = null,
)

data class ClearCredentialRequest(
    @field:NotBlank @field:Size(min = 3, max = 500) val reason: String,
    val expectedVersion: Long? = null,
)
