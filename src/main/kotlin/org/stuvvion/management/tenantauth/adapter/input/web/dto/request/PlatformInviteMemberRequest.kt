package org.stuvvion.management.tenantauth.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.stuvvion.management.tenantauth.domain.model.TenantRole

/** `role` defaults to OWNER: the usual case is giving a hand-created organization the person who will sign in for it. */
data class PlatformInviteMemberRequest(
    @field:NotBlank @field:Size(max = 254) val email: String,
    @field:NotBlank @field:Size(max = 120) val displayName: String,
    val role: TenantRole? = null,
)
