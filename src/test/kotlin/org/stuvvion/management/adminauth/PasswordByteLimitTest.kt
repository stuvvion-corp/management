package org.stuvvion.management.adminauth

import kotlin.test.Test
import kotlin.test.assertFailsWith
import org.stuvvion.management.adminauth.domain.service.PasswordPolicy
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.tenantauth.domain.service.TenantPasswordPolicy

/** BCrypt reads only 72 BYTES; the policies must reject longer passwords at creation, not at login. */
class PasswordByteLimitTest {
    private val alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789" // 62 bytes
    private val ascii72 = alphabet + "abcdefghij"                                               // 72 bytes, accepted
    private val ascii73 = ascii72 + "x"                                                         // 73 bytes, rejected
    private val multibyte = "ñÑ7aB".repeat(9)                                                   // 45 chars, 63 bytes, accepted
    private val overByOneByte = "ñÑ7aB".repeat(10) + "éé"                                       // 52 chars, 74 bytes, rejected

    @Test fun `admin policy accepts exactly 72 bytes and rejects 73`() {
        PasswordPolicy.validate(ascii72, "someone@example.com")
        assertFailsWith<InvalidInputException> { PasswordPolicy.validate(ascii73, "someone@example.com") }
    }

    @Test fun `admin policy counts bytes, not characters`() {
        PasswordPolicy.validate(multibyte, "someone@example.com")
        assertFailsWith<InvalidInputException> { PasswordPolicy.validate(overByOneByte, "someone@example.com") }
    }

    @Test fun `tenant policy has the same limit`() {
        TenantPasswordPolicy.validate(ascii72, "someone@example.com")
        assertFailsWith<InvalidInputException> { TenantPasswordPolicy.validate(ascii73, "someone@example.com") }
        assertFailsWith<InvalidInputException> { TenantPasswordPolicy.validate(overByOneByte, "someone@example.com") }
    }
}
