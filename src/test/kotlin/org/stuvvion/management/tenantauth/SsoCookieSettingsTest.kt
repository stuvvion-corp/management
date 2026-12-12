package org.stuvvion.management.tenantauth

import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.stuvvion.management.tenantauth.adapter.input.web.SsoCookieSettings

class SsoCookieSettingsTest {
    private val settings = SsoCookieSettings(domain = ".stuvvion.com", maxAge = Duration.ofDays(7), allowedOrigins = setOf("https://manager.stuvvion.com", "https://studio.stuvvion.com"))

    @Test fun `cookie is HttpOnly, Secure, Lax, shared across the domain and limited to the auth path`() {
        val c = settings.issue("tok")
        assertTrue(c.isHttpOnly); assertTrue(c.isSecure)
        assertEquals("Lax", c.sameSite); assertEquals(".stuvvion.com", c.domain)
        assertEquals("/api/v1/tenant/auth", c.path); assertEquals(Duration.ofDays(7), c.maxAge)
    }

    @Test fun `clearing expires the cookie immediately`() {
        val c = settings.clear()
        assertEquals("", c.value); assertEquals(Duration.ZERO, c.maxAge); assertTrue(c.isHttpOnly)
    }

    @Test fun `only the configured web origins may use the cookie`() {
        assertTrue(settings.originAllowed("https://studio.stuvvion.com"))
        assertFalse(settings.originAllowed("https://evil.stuvvion.com"))
        assertFalse(settings.originAllowed("http://studio.stuvvion.com"))
        assertFalse(settings.originAllowed(null))
        assertFalse(SsoCookieSettings().originAllowed("https://studio.stuvvion.com")) // no origins configured: nobody
    }
}
