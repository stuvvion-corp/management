package org.stuvvion.management.mail.adapter.output.smtp

import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.mail.javamail.JavaMailSenderImpl
import org.springframework.mail.javamail.MimeMessageHelper
import org.stuvvion.management.credentials.api.CredentialDefinition
import org.stuvvion.management.mail.api.MailDeliveryException
import org.stuvvion.management.mail.api.model.EmailMessage
import org.stuvvion.management.mail.application.port.output.EmailProvider

/** Plain SMTP with STARTTLS (blocking → elastic thread). The sender is rebuilt only when its settings change. */
class SmtpEmailProvider : EmailProvider {
    override val id = "smtp"

    override val settings = listOf(
        CredentialDefinition(HOST, "mail", "SMTP: servidor", secret = false, bootstrapProperty = "management.adminauth.smtp.host", envVar = "SMTP_HOST",
            pattern = Regex("^[A-Za-z0-9.-]{1,253}$")),
        CredentialDefinition(PORT, "mail", "SMTP: puerto", secret = false, bootstrapProperty = "management.adminauth.smtp.port", envVar = "SMTP_PORT",
            pattern = Regex("^[0-9]{2,5}$")),
        CredentialDefinition(USERNAME, "mail", "SMTP: usuario", secret = false, bootstrapProperty = "management.adminauth.smtp.username", envVar = "SMTP_USER",
            maxLength = 320),
        CredentialDefinition(PASSWORD, "mail", "SMTP: contraseña", secret = true, bootstrapProperty = "management.adminauth.smtp.password", envVar = "SMTP_PASSWORD",
            maxLength = 1024),
    )

    private data class Cfg(val host: String, val port: Int, val user: String?, val password: String?)
    private val cached = AtomicReference<Pair<Cfg, JavaMailSenderImpl>?>(null)

    override fun isConfigured(config: Map<String, String?>) = !config[HOST].isNullOrBlank()

    override suspend fun send(message: EmailMessage, config: Map<String, String?>) {
        val host = config[HOST]?.takeIf { it.isNotBlank() } ?: throw MailDeliveryException("SMTP host is not configured")
        val cfg = Cfg(host, config[PORT]?.toIntOrNull() ?: 587, config[USERNAME]?.takeIf { it.isNotBlank() }, config[PASSWORD])
        val sender = senderFor(cfg)
        withContext(Dispatchers.IO) {
            val mime = sender.createMimeMessage()
            MimeMessageHelper(mime, message.html != null, "UTF-8").apply {
                setFrom(message.from); setTo(message.to.toTypedArray()); setSubject(message.subject)
                message.replyTo?.let { setReplyTo(it) }
                if (message.html != null) setText(message.text, message.html) else setText(message.text, false)
            }
            sender.send(mime)
        }
    }

    private fun senderFor(cfg: Cfg): JavaMailSenderImpl {
        cached.get()?.takeIf { it.first == cfg }?.let { return it.second }
        val sender = JavaMailSenderImpl().apply {
            host = cfg.host; port = cfg.port
            if (cfg.user != null) { username = cfg.user; password = cfg.password }
            javaMailProperties["mail.smtp.auth"] = (cfg.user != null).toString()
            javaMailProperties["mail.smtp.starttls.enable"] = "true"
            javaMailProperties["mail.smtp.connectiontimeout"] = "5000"
            javaMailProperties["mail.smtp.timeout"] = "10000"
        }
        cached.set(cfg to sender)
        return sender
    }

    companion object {
        const val HOST = "smtp.host"
        const val PORT = "smtp.port"
        const val USERNAME = "smtp.username"
        const val PASSWORD = "smtp.password"
    }
}
