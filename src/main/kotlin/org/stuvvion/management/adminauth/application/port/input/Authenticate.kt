package org.stuvvion.management.adminauth.application.port.input

import java.util.UUID
import org.stuvvion.management.adminauth.application.command.ClientInfo
import org.stuvvion.management.adminauth.application.result.IssuedTokens
import org.stuvvion.management.adminauth.application.result.LoginResult

/** Equivalente a Fortify: login, desafío de dos factores, renovación y cierre de sesión. */
interface Authenticate {
    suspend fun login(email: String, password: String, client: ClientInfo): LoginResult
    /** Exactamente uno de [code] (TOTP) o [recoveryCode]. null = inválido. */
    suspend fun twoFactorChallenge(challengeToken: String, code: String?, recoveryCode: String?, client: ClientInfo): IssuedTokens?
    suspend fun refresh(refreshToken: String, client: ClientInfo): IssuedTokens?
    suspend fun logout(userId: UUID, sessionId: UUID, client: ClientInfo)
}
