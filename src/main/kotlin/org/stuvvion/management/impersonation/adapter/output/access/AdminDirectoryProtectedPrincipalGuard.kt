package org.stuvvion.management.impersonation.adapter.output.access

import org.stuvvion.management.adminauth.api.PlatformAdminLookup
import org.stuvvion.management.impersonation.application.port.output.ProtectedPrincipalGuard

/**
 * Any platform administrator (an account of the admin directory) is protected from impersonation.
 * FAIL-CLOSED: if the directory cannot be queried, the subject is treated as protected.
 */
class AdminDirectoryProtectedPrincipalGuard(private val admins: PlatformAdminLookup) : ProtectedPrincipalGuard {
    override suspend fun isProtected(userId: String): Boolean = try {
        admins.isPlatformAdmin(userId)
    } catch (e: Exception) {
        true
    }
}
