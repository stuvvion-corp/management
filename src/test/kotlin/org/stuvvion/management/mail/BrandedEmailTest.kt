package org.stuvvion.management.mail

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.stuvvion.management.mail.api.BrandedEmail

class BrandedEmailTest {
    @Test fun `renders brand header, button, details and a plain text twin`() {
        val c = BrandedEmail.render("Confirma tu correo", listOf("Hola Ana,"), BrandedEmail.Action("Confirmar", "https://manager.stuvvion.com/verify?token=abc"), listOf("Importe" to "15.00 USD"))
        assertTrue(c.html.contains("STUVVION") && c.html.contains("href=\"https://manager.stuvvion.com/verify?token=abc\"") && c.html.contains("Importe"))
        assertTrue(c.text.contains("Confirmar: https://manager.stuvvion.com/verify?token=abc") && c.text.contains("Importe: 15.00 USD"))
    }

    @Test fun `escapes variable text and refuses non-http links`() {
        val c = BrandedEmail.render("<b>x</b>", listOf("Hola <script>alert(1)</script> & co"), BrandedEmail.Action("Ir", "javascript:alert(1)"))
        assertFalse(c.html.contains("<script>")); assertFalse(c.html.contains("javascript:")); assertTrue(c.html.contains("&lt;script&gt;"))
        assertFalse(c.text.contains("javascript:"))
    }
}
