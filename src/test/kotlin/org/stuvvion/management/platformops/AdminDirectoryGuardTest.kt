package org.stuvvion.management.platformops

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.stuvvion.management.adminauth.api.PlatformAdminLookup
import org.stuvvion.management.impersonation.adapter.output.access.AdminDirectoryProtectedPrincipalGuard
import org.stuvvion.management.impersonation.adapter.output.access.CompositeProtectedPrincipalGuard
import org.stuvvion.management.impersonation.adapter.output.access.ConfigProtectedPrincipalGuard

class AdminDirectoryGuardTest {
    private val admins = object : PlatformAdminLookup {
        override suspend fun isPlatformAdmin(subjectId: String) = subjectId == "admin-1"
    }

    @Test fun `platform administrators are protected, customers are not`() = runTest {
        val guard = AdminDirectoryProtectedPrincipalGuard(admins)
        assertTrue(guard.isProtected("admin-1"))
        assertFalse(guard.isProtected("tenant-user-9"))
    }

    @Test fun `directory failure is fail-closed`() = runTest {
        val broken = object : PlatformAdminLookup {
            override suspend fun isPlatformAdmin(subjectId: String): Boolean = error("db down")
        }
        assertTrue(AdminDirectoryProtectedPrincipalGuard(broken).isProtected("anyone"))
    }

    @Test fun `composite protects when either guard does`() = runTest {
        val guard = CompositeProtectedPrincipalGuard(listOf(ConfigProtectedPrincipalGuard(setOf("vip")), AdminDirectoryProtectedPrincipalGuard(admins)))
        assertTrue(guard.isProtected("vip"))
        assertTrue(guard.isProtected("admin-1"))
        assertFalse(guard.isProtected("someone"))
    }
}
