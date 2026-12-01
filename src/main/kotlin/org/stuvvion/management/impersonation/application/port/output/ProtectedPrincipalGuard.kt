package org.stuvvion.management.impersonation.application.port.output

/** Identidades que jamás pueden ser suplantadas (administradores de plataforma). */
interface ProtectedPrincipalGuard {
    suspend fun isProtected(userId: String): Boolean
}
