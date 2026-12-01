package org.stuvvion.management.tenantauth.application.port.input

import org.stuvvion.management.tenantauth.application.command.TenantClientInfo

interface RecoverTenantPassword {
    suspend fun forgotPassword(email: String, client: TenantClientInfo)
    /** Sirve para restablecer (RESET_PASSWORD) y para aceptar una invitación (INVITE: además verifica el correo). */
    suspend fun resetPassword(token: String, newPassword: String, client: TenantClientInfo)
}
