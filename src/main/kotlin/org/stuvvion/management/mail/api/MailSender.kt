package org.stuvvion.management.mail.api

import org.stuvvion.management.mail.api.model.EmailMessage

/**
 * Published API for sending email. Callers never know which provider is used: it is chosen at send time from the
 * `mail.provider` setting (credentials area in Manager, or `MAIL_PROVIDER` in the environment). Throws [MailDeliveryException]
 * when the active provider rejects the message.
 */
interface MailSender {
    suspend fun send(message: EmailMessage)
}

class MailDeliveryException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
