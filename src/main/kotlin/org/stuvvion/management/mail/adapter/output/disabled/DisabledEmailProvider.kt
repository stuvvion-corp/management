package org.stuvvion.management.mail.adapter.output.disabled

import org.slf4j.LoggerFactory
import org.stuvvion.management.credentials.api.CredentialDefinition
import org.stuvvion.management.mail.api.model.EmailMessage
import org.stuvvion.management.mail.application.port.output.EmailProvider

/** No provider configured: nothing is sent and the message body is NOT logged (it may contain one-time tokens). */
class DisabledEmailProvider : EmailProvider {
    private val log = LoggerFactory.getLogger(DisabledEmailProvider::class.java)
    override val id = "disabled"
    override val settings: List<CredentialDefinition> = emptyList()
    override fun isConfigured(config: Map<String, String?>) = true

    override suspend fun send(message: EmailMessage, config: Map<String, String?>) =
        log.warn("No email provider configured (mail.provider / RESEND_API_KEY / SMTP_HOST): email '{}' was not sent", message.category)
}
