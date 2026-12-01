package org.stuvvion.management.adminauth.application.result

sealed interface LoginResult {
    data class Success(val tokens: IssuedTokens) : LoginResult
    data class MfaRequired(val challengeToken: String) : LoginResult
    /** Credenciales inválidas, cuenta bloqueada o deshabilitada. El motivo real solo se audita; al cliente se responde igual. */
    data object Rejected : LoginResult
}
