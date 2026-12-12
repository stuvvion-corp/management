package org.stuvvion.management.shared.domain.service

object PlatformRoleScopes {
    const val ADMIN = "platform-admin"
    const val BILLING = "platform-billing"
    const val SUPPORT = "platform-support"
    /** Single trusted account that may approve its own requests (the four-eyes rule does not apply to it). */
    const val SUPERADMIN = "platform-superadmin"
    const val SELF_APPROVE_SCOPE = "approvals:self-approve"
    const val CREDENTIALS_WRITE_SCOPE = "credentials:write"

    private val READ_ONLY = setOf(
        "organizations:read", "applications:read", "plans:read", "subscriptions:read",
        "entitlements:read:platform", "usage:read:platform", "invoices:read:platform", "audit:read",
        "approvals:read", "impersonation:read", "incidents:read", "integrations:read", "devices:manage", "payments:read", "account:manage", "privacy:read",
    )

    private val ADMIN_SCOPES: Set<String> = READ_ONLY + setOf(
            "organizations:write", "plans:write", "plans:publish", "subscriptions:write",
            "billing:read", "billing:write", "platform:operate",
            // Principio de cuatro ojos: quien solicita no puede aprobar; hacen falta DOS administradores distintos.
            "approvals:request", "approvals:decide", "impersonation:start", "impersonation:revoke", "incidents:write", "integrations:write", "payments:refund", "payments:reconcile", "users:security", "privacy:write",
            // Credentials area: platform admins see the masked state of integration credentials.
            "credentials:read",
    )

    private val BY_ROLE: Map<String, Set<String>> = mapOf(
        SUPPORT to READ_ONLY,
        BILLING to setOf(
            "organizations:read", "applications:read", "plans:read", "subscriptions:read",
            "entitlements:read:platform", "usage:read:platform", "invoices:read:platform",
            "billing:read", "billing:write",
            "approvals:read", "approvals:request", "incidents:read", "integrations:read", "devices:manage", "payments:read", "payments:reconcile", "account:manage",
        ),
        ADMIN to ADMIN_SCOPES,
        // Only the super admin may change integration credentials (API keys, SMTP…) or send test emails.
        SUPERADMIN to ADMIN_SCOPES + setOf(SELF_APPROVE_SCOPE, CREDENTIALS_WRITE_SCOPE),
    )

    /** Read-only catalogue (role -> scopes) for the roles and permissions screen. */
    fun catalog(): Map<String, Set<String>> = BY_ROLE

    fun scopesFor(roles: Collection<String>): Set<String> = roles.flatMapTo(linkedSetOf()) { BY_ROLE[it].orEmpty() }
}