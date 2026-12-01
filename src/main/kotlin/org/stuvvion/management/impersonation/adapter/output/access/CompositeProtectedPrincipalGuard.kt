package org.stuvvion.management.impersonation.adapter.output.access

import org.stuvvion.management.impersonation.application.port.output.ProtectedPrincipalGuard

/** Protegido si CUALQUIERA de las guardias lo marca (p. ej. lista configurada + directorio de administradores). */
class CompositeProtectedPrincipalGuard(private val guards: List<ProtectedPrincipalGuard>) : ProtectedPrincipalGuard {
    override suspend fun isProtected(userId: String): Boolean = guards.any { it.isProtected(userId) }
}
