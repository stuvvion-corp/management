package org.stuvvion.management.tenantauth.application.port.input

import java.util.UUID
import org.stuvvion.management.tenantauth.application.command.TenantClientInfo
import org.stuvvion.management.tenantauth.application.result.TenantTokens

interface AuthenticateTenant {
    /** null = credenciales inválidas, cuenta bloqueada/deshabilitada u organización suspendida (no se distingue). */
    suspend fun login(email: String, password: String, client: TenantClientInfo): TenantTokens?
    suspend fun refresh(refreshToken: String, client: TenantClientInfo): TenantTokens?
    suspend fun logout(userId: UUID, sessionId: UUID, client: TenantClientInfo)
}
