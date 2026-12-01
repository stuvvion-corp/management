package org.stuvvion.management.adminauth.application.port.input

import org.stuvvion.management.adminauth.application.command.ClientInfo

interface RecoverPassword {
    /** Siempre responde igual exista o no el correo (anti-enumeración). */
    suspend fun forgotPassword(email: String, client: ClientInfo)
    /** Sirve también para el alta por invitación. Revoca todas las sesiones del usuario. */
    suspend fun resetPassword(token: String, newPassword: String, client: ClientInfo)
}
