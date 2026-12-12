package org.stuvvion.management.mail.application.service

import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.credentials.api.CredentialResolver
import org.stuvvion.management.mail.api.MailDeliveryException
import org.stuvvion.management.mail.api.MailSender
import org.stuvvion.management.mail.api.model.EmailMessage
import org.stuvvion.management.mail.application.port.input.SendTestEmail
import org.stuvvion.management.mail.application.port.output.EmailProvider
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.model.Actor

/**
 * Picks the active [EmailProvider] on every send, so a change made in the credentials area applies without a restart.
 * `mail.provider` selects it explicitly; when it is not set, the first provider whose settings are complete is used
 * (registration order: Resend, then SMTP), and with none configured the `disabled` provider only logs a warning.
 */
class RoutingMailSender(
    private val providers: List<EmailProvider>,
    private val credentials: CredentialResolver,
    private val audit: AuditRecorder,
    private val testFrom: String,
) : MailSender, SendTestEmail {

    init {
        require(providers.map { it.id }.toSet().size == providers.size) { "duplicate email provider id" }
        require(providers.any { it.id == DISABLED }) { "the '$DISABLED' email provider must be registered" }
    }

    override suspend fun send(message: EmailMessage) {
        val (provider, config) = active()
        try {
            provider.send(message, config)
        } catch (e: MailDeliveryException) {
            throw e
        } catch (e: Exception) {
            throw MailDeliveryException("email provider '${provider.id}' failed: ${e.javaClass.simpleName}", e)
        }
    }

    override suspend fun sendTest(actor: Actor, to: String): String {
        if (!EMAIL.matches(to)) throw InvalidInputException("invalid recipient")
        val (provider, config) = active()
        if (provider.id == DISABLED) throw InvalidInputException("no email provider is configured")
        val outcome = runCatching {
            provider.send(
                EmailMessage(
                    from = testFrom, to = listOf(to), subject = "Prueba de correo de STUVVION Management",
                    text = "Este es un correo de prueba enviado desde el área de credenciales de Manager con el proveedor '${provider.id}'.",
                    category = "mail.test",
                ),
                config,
            )
        }
        audit.record(
            AuditRecord(
                actor, "mail.test", "mail_provider", provider.id, null,
                if (outcome.isSuccess) AuditOutcome.SUCCESS else AuditOutcome.FAILURE, null,
                mapOf("recipientDomain" to to.substringAfterLast('@').lowercase()),
            ),
        )
        outcome.exceptionOrNull()?.let { throw MailDeliveryException("test email failed with provider '${provider.id}': ${it.message ?: it.javaClass.simpleName}", it) }
        return provider.id
    }

    private suspend fun active(): Pair<EmailProvider, Map<String, String?>> {
        val chosen = credentials.get(PROVIDER_KEY)?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (chosen != null) {
            val p = providers.firstOrNull { it.id == chosen } ?: throw MailDeliveryException("unknown email provider '$chosen'")
            return p to configOf(p)
        }
        for (p in providers) {
            if (p.id == DISABLED) continue
            val cfg = configOf(p)
            if (p.isConfigured(cfg)) return p to cfg
        }
        val disabled = providers.first { it.id == DISABLED }
        return disabled to emptyMap()
    }

    private suspend fun configOf(p: EmailProvider): Map<String, String?> = p.settings.associate { it.key to credentials.get(it.key) }

    companion object {
        const val PROVIDER_KEY = "mail.provider"
        const val INTEGRATION = "mail"
        const val DISABLED = "disabled"
        private val EMAIL = Regex("^[^@\\s]{1,64}@[^@\\s]{1,255}\\.[^@\\s]{2,}$")
    }
}
