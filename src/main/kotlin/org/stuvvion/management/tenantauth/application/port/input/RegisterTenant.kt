package org.stuvvion.management.tenantauth.application.port.input

import org.stuvvion.management.tenantauth.application.command.RegisterTenantCommand
import org.stuvvion.management.tenantauth.application.command.TenantClientInfo

interface RegisterTenant {
    /** Respuesta deliberadamente igual exista o no el correo (anti-enumeración); la verificación llega por correo. */
    suspend fun register(command: RegisterTenantCommand, client: TenantClientInfo)
    suspend fun verifyEmail(token: String, client: TenantClientInfo): Boolean
    suspend fun resendVerification(email: String, client: TenantClientInfo)
}
