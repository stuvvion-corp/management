package org.stuvvion.management.adminauth.domain.service

import org.stuvvion.management.shared.domain.exception.InvalidInputException

/** Política de contraseña (NIST 800-63B): longitud mínima y no trivial; sin reglas de composición arbitrarias. */
object PasswordPolicy {
    private val COMMON = setOf("password1234", "123456789012", "qwertyuiop12", "administrator", "stuvvion12345", "changeme1234")

    fun validate(password: String, email: String) {
        if (password.length < 12) throw InvalidInputException("password must be at least 12 characters")
        if (password.length > 128) throw InvalidInputException("password must be at most 128 characters")
        // BCrypt only reads the first 72 BYTES: a longer password would be accepted here and never match at login.
        if (password.toByteArray(Charsets.UTF_8).size > 72) throw InvalidInputException("password must be at most 72 bytes in UTF-8")
        val lower = password.lowercase()
        if (lower in COMMON || lower == email.lowercase() || lower.contains(email.substringBefore('@').lowercase().takeIf { it.length >= 4 } ?: "\u0000"))
            throw InvalidInputException("password is too easy to guess")
        if (password.toSet().size < 5) throw InvalidInputException("password is too repetitive")
    }
}
