package org.stuvvion.management.adminauth.adapter.output.mail

import org.slf4j.LoggerFactory
import org.stuvvion.management.adminauth.application.port.output.AuthMailer

/** Sin SMTP configurado: no envía nada y NO registra el token (sería un secreto en logs). */
class DisabledAuthMailer : AuthMailer {
    private val log = LoggerFactory.getLogger(DisabledAuthMailer::class.java)

    override suspend fun sendPasswordReset(email: String, name: String, token: String) = warn()

    override suspend fun sendInvitation(email: String, name: String, token: String) = warn()

    private fun warn() = log.warn("SMTP no configurado (SMTP_HOST): no se envió el correo de seguridad")
}
