package org.stuvvion.management.adminauth.application.port.input

import java.util.UUID
import org.stuvvion.management.adminauth.application.command.ClientInfo
import org.stuvvion.management.adminauth.application.result.AccountOverview
import org.stuvvion.management.adminauth.application.result.TwoFactorSetup
import org.stuvvion.management.adminauth.domain.model.AdminSession

interface ManageMyAccount {
    suspend fun overview(userId: UUID): AccountOverview
    suspend fun changePassword(userId: UUID, sessionId: UUID, current: String, new: String, client: ClientInfo)
    suspend fun beginTwoFactor(userId: UUID, password: String, client: ClientInfo): TwoFactorSetup
    /** Confirma con un código TOTP y devuelve los códigos de recuperación (se muestran una sola vez). */
    suspend fun confirmTwoFactor(userId: UUID, code: String, client: ClientInfo): List<String>
    suspend fun disableTwoFactor(userId: UUID, password: String, client: ClientInfo)
    suspend fun regenerateRecoveryCodes(userId: UUID, password: String, client: ClientInfo): List<String>
    suspend fun sessions(userId: UUID): List<AdminSession>
    suspend fun revokeSession(userId: UUID, sessionId: UUID, client: ClientInfo)
    suspend fun logoutEverywhere(userId: UUID, keepSessionId: UUID?, client: ClientInfo)
}
