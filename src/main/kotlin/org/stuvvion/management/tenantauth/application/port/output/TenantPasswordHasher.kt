package org.stuvvion.management.tenantauth.application.port.output

interface TenantPasswordHasher {
    fun hash(raw: String): String
    /** Con [hash] nulo compara contra uno ficticio para igualar tiempos (anti-enumeración). */
    fun matches(raw: String, hash: String?): Boolean
}
