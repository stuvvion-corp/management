package org.stuvvion.management.adminauth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.stuvvion.management.adminauth.domain.service.PasswordPolicy
import org.stuvvion.management.adminauth.domain.service.Totp
import org.stuvvion.management.shared.domain.exception.InvalidInputException

class TotpAndPolicyTest {
    // Secreto de pruebas de RFC 6238 ("12345678901234567890") en base32; a t=59 s el HOTP de 6 dígitos es 287082.
    private val rfcSecret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"

    @Test fun `RFC 6238 vector`() {
        assertEquals("287082", Totp.hotp(Totp.decode(rfcSecret)!!, Totp.step(59)))
        assertNotNull(Totp.verify(rfcSecret, "287082", 59, null))
    }

    @Test fun `a code cannot be replayed`() {
        val step = Totp.verify(rfcSecret, "287082", 59, null)!!
        assertNull(Totp.verify(rfcSecret, "287082", 59, step))
    }

    @Test fun `wrong or malformed codes are rejected`() {
        assertNull(Totp.verify(rfcSecret, "000000", 59, null))
        assertNull(Totp.verify(rfcSecret, "12345", 59, null))
        assertNull(Totp.verify(rfcSecret, "abcdef", 59, null))
    }

    @Test fun `generated secret round-trips base32`() {
        val s = Totp.newSecret()
        assertEquals(32, s.length)
        assertEquals(20, Totp.decode(s)!!.size)
    }

    @Test fun `password policy`() {
        PasswordPolicy.validate("correct horse battery", "a@b.com")
        assertFailsWith<InvalidInputException> { PasswordPolicy.validate("short", "a@b.com") }
        assertFailsWith<InvalidInputException> { PasswordPolicy.validate("aaaaaaaaaaaaaaaa", "a@b.com") }
        assertFailsWith<InvalidInputException> { PasswordPolicy.validate("password1234", "a@b.com") }
        assertFailsWith<InvalidInputException> { PasswordPolicy.validate("maria.perez-2026!", "maria.perez@x.com") }
    }
}
