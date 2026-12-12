package org.stuvvion.management.shared

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertEquals
import org.stuvvion.management.shared.domain.service.PlatformRoleScopes

class PlatformRoleScopesTest {
    @Test
    fun `support is read only apart from self-service scopes`() {
        val selfService = setOf("account:manage", "devices:manage")
        val scopes = PlatformRoleScopes.scopesFor(listOf("platform-support"))
        assertTrue(scopes.isNotEmpty(), "platform-support has no scopes")
        val writable = scopes.filterNot {
            it in selfService || it.endsWith(":read") || it.endsWith(":read:platform")
        }
        assertEquals(emptyList(), writable, "platform-support has non-read scopes")
    }

    @Test
    fun `only admin can publish plans or operate the platform`() {
        listOf("platform-support", "platform-billing", "unknown").forEach {
            val s = PlatformRoleScopes.scopesFor(listOf(it))
            assertFalse("plans:publish" in s); assertFalse("platform:operate" in s); assertFalse("organizations:write" in s)
        }
        assertTrue("plans:publish" in PlatformRoleScopes.scopesFor(listOf("platform-admin")))
    }

    @Test
    fun `billing can bill but not manage plans`() {
        val s = PlatformRoleScopes.scopesFor(listOf("platform-billing"))
        assertTrue("billing:write" in s)
        assertFalse("plans:write" in s)
    }

    @Test
    fun `only the super admin can change credentials, admins can read them masked`() {
        assertTrue("credentials:write" in PlatformRoleScopes.scopesFor(listOf("platform-superadmin")))
        assertTrue("credentials:read" in PlatformRoleScopes.scopesFor(listOf("platform-admin")))
        listOf("platform-admin", "platform-billing", "platform-support").forEach {
            assertFalse("credentials:write" in PlatformRoleScopes.scopesFor(listOf(it)), it)
        }
        listOf("platform-billing", "platform-support").forEach {
            assertFalse("credentials:read" in PlatformRoleScopes.scopesFor(listOf(it)), it)
        }
    }
}
