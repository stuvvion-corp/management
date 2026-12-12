package org.stuvvion.management.mail.application.port.output

import org.stuvvion.management.credentials.api.CredentialDefinition
import org.stuvvion.management.mail.api.model.EmailMessage

/**
 * One email provider (Resend, SMTP, SES…). To add a provider: implement this interface in `mail.adapter.output.<provider>`
 * and register it as a bean. Its [settings] show up automatically in the credentials area of Manager, and `mail.provider`
 * accepts its [id]. Nothing else changes.
 */
interface EmailProvider {
    /** Value of `mail.provider` that selects this provider (lowercase). */
    val id: String

    /** Settings and secrets the provider needs; they are stored, encrypted and audited by the credentials module. */
    val settings: List<CredentialDefinition>

    /** True when [config] holds what the provider needs to send (used to pick a provider when `mail.provider` is not set). */
    fun isConfigured(config: Map<String, String?>): Boolean

    /** Sends [message]; [config] holds the current value of every key in [settings]. Throws when the provider rejects it. */
    suspend fun send(message: EmailMessage, config: Map<String, String?>)
}
