package org.stuvvion.management.tenantauth.adapter.input.web.dto.response

import java.util.UUID

data class SsoIdentityResponse(
    val userId: UUID, val email: String, val displayName: String, val role: String, val emailVerified: Boolean,
    val organizationId: UUID, val organizationSlug: String, val organizationName: String, val appKey: String,
    val subscriptionStatus: String, val planVersionId: UUID,
)
