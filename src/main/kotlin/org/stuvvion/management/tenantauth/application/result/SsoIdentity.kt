package org.stuvvion.management.tenantauth.application.result

import java.util.UUID

/** Lo que una app recibe al canjear un código SSO: quién es, de qué organización y en qué estado está su suscripción a ESA app. */
data class SsoIdentity(
    val userId: UUID,
    val email: String,
    val displayName: String,
    val role: String,
    val emailVerified: Boolean,
    val organizationId: UUID,
    val organizationSlug: String,
    val organizationName: String,
    val appKey: String,
    val subscriptionStatus: String,
    val planVersionId: UUID,
)
