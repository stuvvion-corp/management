package org.stuvvion.management.tenantauth.adapter.output.security

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.stuvvion.management.tenantauth.application.port.output.TenantPasswordHasher

/** bcrypt coste 12. Con hash nulo compara contra uno ficticio para igualar tiempos (anti-enumeración). */
class BCryptTenantPasswordHasher(strength: Int = 12) : TenantPasswordHasher {
    private val encoder = BCryptPasswordEncoder(strength)
    private val dummy: String = hash("not-a-real-password-for-timing")

    override fun hash(raw: String): String =
        requireNotNull(encoder.encode(raw)) { "BCrypt devolvió un hash nulo" }

    override fun matches(raw: String, hash: String?): Boolean {
        // bcrypt trunca a 72 bytes: se rechaza en lugar de comparar un prefijo.
        if (raw.toByteArray().size > 72) { encoder.matches("x", dummy); return false }
        return if (hash == null) { encoder.matches(raw, dummy); false } else encoder.matches(raw, hash)
    }
}