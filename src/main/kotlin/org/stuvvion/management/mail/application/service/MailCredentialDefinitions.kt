package org.stuvvion.management.mail.application.service

import org.stuvvion.management.credentials.api.CredentialContributor
import org.stuvvion.management.credentials.api.CredentialDefinition
import org.stuvvion.management.mail.application.port.output.EmailProvider

/** Publishes `mail.provider` and the settings of every registered [EmailProvider] to the credentials area. */
class MailCredentialDefinitions(private val providers: List<EmailProvider>) : CredentialContributor {
    override fun definitions(): List<CredentialDefinition> = listOf(
        CredentialDefinition(
            key = RoutingMailSender.PROVIDER_KEY, integration = RoutingMailSender.INTEGRATION, label = "Proveedor de correo",
            description = "Proveedor activo para los correos de Management. Sin valor: se usa el primero que esté configurado.",
            secret = false, bootstrapProperty = "management.mail.provider", envVar = "MAIL_PROVIDER",
            allowedValues = providers.map { it.id },
        ),
    ) + providers.flatMap { it.settings }
}
