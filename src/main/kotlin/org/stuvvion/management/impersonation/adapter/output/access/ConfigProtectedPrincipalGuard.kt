package org.stuvvion.management.impersonation.adapter.output.access

import org.stuvvion.management.impersonation.application.port.output.ProtectedPrincipalGuard

/**
 * `[VERIFICAR]` Lista configurada (`management.impersonation.protected-subjects`). Limitación conocida: Management no tiene directorio
 * de usuarios (lo tiene el directorio de administradores); la evolución es consultar el directorio de administradores y rechazar a cualquier sujeto con rol `platform-*`.
 */
class ConfigProtectedPrincipalGuard(private val protectedSubjects: Set<String>) : ProtectedPrincipalGuard {
    override suspend fun isProtected(userId: String): Boolean = userId in protectedSubjects
}
