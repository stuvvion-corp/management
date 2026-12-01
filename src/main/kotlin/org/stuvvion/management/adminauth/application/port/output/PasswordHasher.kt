package org.stuvvion.management.adminauth.application.port.output

interface PasswordHasher {
    fun hash(raw: String): String
    fun matches(raw: String, hash: String?): Boolean
}
