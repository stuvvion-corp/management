package org.stuvvion.management.adminauth.domain.model

/** Roles válidos de plataforma (los mismos que traduce PlatformRoleScopes a scopes). */
object AdminRoles {
    val ALL: Set<String> = setOf("platform-superadmin", "platform-admin", "platform-billing", "platform-support")
    const val SUPERADMIN = "platform-superadmin"
}
