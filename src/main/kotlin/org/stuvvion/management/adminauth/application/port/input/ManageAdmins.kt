package org.stuvvion.management.adminauth.application.port.input

import java.util.UUID
import org.stuvvion.management.adminauth.application.command.ClientInfo
import org.stuvvion.management.adminauth.application.command.CreateAdminCommand
import org.stuvvion.management.adminauth.application.command.ResetAdminMfaCommand
import org.stuvvion.management.adminauth.domain.model.AdminUser
import org.stuvvion.management.shared.domain.model.Actor

/** Administración de cuentas de administrador (solo platform-admin). Todo con motivo y auditoría. */
interface ManageAdmins {
    suspend fun list(limit: Int): List<AdminUser>
    suspend fun create(actor: Actor, command: CreateAdminCommand, client: ClientInfo): AdminUser
    suspend fun setRoles(actor: Actor, targetId: UUID, roles: Set<String>, reason: String, client: ClientInfo): AdminUser
    suspend fun setEnabled(actor: Actor, targetId: UUID, enabled: Boolean, reason: String, client: ClientInfo): AdminUser
    suspend fun revokeSessions(actor: Actor, targetId: UUID, reason: String, client: ClientInfo)
    suspend fun resendInvitation(actor: Actor, targetId: UUID, client: ClientInfo)
    suspend fun resetMfa(actor: Actor, command: ResetAdminMfaCommand, client: ClientInfo)
}
