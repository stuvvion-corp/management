package org.stuvvion.management.adminauth.adapter.input.web.controller

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.shared.domain.service.PlatformRoleScopes

data class RoleResponse(val role: String, val description: String, val scopes: List<String>)

/** Read-only catalogue of platform roles and the scopes each one carries (source of truth: PlatformRoleScopes). */
@RestController
@RequestMapping("/api/v1/platform/admin-roles")
class AdminRolesController {
    private val descriptions = mapOf(
        PlatformRoleScopes.SUPERADMIN to "Full control. The only role that can approve its own four-eyes requests and grant this role.",
        PlatformRoleScopes.ADMIN to "Operates the platform. Needs a second administrator to approve sensitive actions.",
        PlatformRoleScopes.BILLING to "Billing, invoices and payment reconciliation. Cannot change customers or plans.",
        PlatformRoleScopes.SUPPORT to "Read-only access for support and audit.",
    )

    @GetMapping
    fun list(): List<RoleResponse> = PlatformRoleScopes.catalog().map { (role, scopes) ->
        RoleResponse(role, descriptions[role].orEmpty(), scopes.sorted())
    }.sortedBy { r -> listOf(PlatformRoleScopes.SUPERADMIN, PlatformRoleScopes.ADMIN, PlatformRoleScopes.BILLING, PlatformRoleScopes.SUPPORT).indexOf(r.role) }
}
