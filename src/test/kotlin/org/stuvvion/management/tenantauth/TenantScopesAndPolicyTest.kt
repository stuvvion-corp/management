package org.stuvvion.management.tenantauth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.stuvvion.management.organizations.domain.service.CustomerSlugs
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.tenantauth.domain.model.TenantRole
import org.stuvvion.management.tenantauth.domain.service.TenantOpaqueTokens
import org.stuvvion.management.tenantauth.domain.service.TenantPasswordPolicy
import org.stuvvion.management.tenantauth.domain.service.TenantScopes

class TenantScopesAndPolicyTest {
    @Test fun `scopes escalate only with verification and ownership`() {
        assertEquals(setOf("tenant:profile"), TenantScopes.forUser(TenantRole.OWNER, false))
        assertTrue("tenant:subscribe" in TenantScopes.forUser(TenantRole.OWNER, true))
        assertTrue("tenant:subscribe" !in TenantScopes.forUser(TenantRole.MEMBER, true))
        assertTrue("tenant:members:manage" !in TenantScopes.forUser(TenantRole.MEMBER, true))
        assertTrue("tenant:sso:validate" !in TenantScopes.forUser(TenantRole.OWNER, true)) // solo cuentas de servicio
    }

    @Test fun `password policy`() {
        assertFailsWith<InvalidInputException> { TenantPasswordPolicy.validate("short", "a@b.com") }
        assertFailsWith<InvalidInputException> { TenantPasswordPolicy.validate("aaaaaaaaaaaaaaaa", "a@b.com") }
        assertFailsWith<InvalidInputException> { TenantPasswordPolicy.validate("mariana-lopez-2026", "mariana@acme.com") }
        TenantPasswordPolicy.validate("Correct-horse-battery-9", "ana@acme.com")
    }

    @Test fun `opaque tokens are unique and hashed deterministically`() {
        val a = TenantOpaqueTokens.newToken(); val b = TenantOpaqueTokens.newToken()
        assertNotEquals(a, b); assertEquals(TenantOpaqueTokens.hash(a), TenantOpaqueTokens.hash(a)); assertNotEquals(a, TenantOpaqueTokens.hash(a))
    }

    @Test fun `customer slugs are valid and unique-ish`() {
        val re = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")
        listOf("Acme S.A.", "  ¡¡¡  ", "Ñandú & Hijos", "x".repeat(200)).forEach { assertTrue(re.matches(CustomerSlugs.from(it)), it) }
        assertNotEquals(CustomerSlugs.from("Acme"), CustomerSlugs.from("Acme"))
    }
}
