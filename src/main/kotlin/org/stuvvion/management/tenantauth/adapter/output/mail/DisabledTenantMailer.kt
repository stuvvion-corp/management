package org.stuvvion.management.tenantauth.adapter.output.mail

import org.slf4j.LoggerFactory
import org.stuvvion.management.tenantauth.application.port.output.TenantMailer

/** Sin SMTP: no envía nada y NO registra el token (sería un secreto en logs). */
class DisabledTenantMailer : TenantMailer {
    private val log = LoggerFactory.getLogger(DisabledTenantMailer::class.java)

    override suspend fun sendEmailVerification(email: String, name: String, token: String) = warn()
    override suspend fun sendPasswordReset(email: String, name: String, token: String) = warn()
    override suspend fun sendInvitation(email: String, name: String, organizationName: String, inviterName: String, token: String) = warn()

    private fun warn() = log.warn("SMTP no configurado (SMTP_HOST): no se envió el correo al cliente")
}
