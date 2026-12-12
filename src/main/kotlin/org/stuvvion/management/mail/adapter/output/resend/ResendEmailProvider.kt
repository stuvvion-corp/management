package org.stuvvion.management.mail.adapter.output.resend

import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.slf4j.LoggerFactory
import org.springframework.http.MediaType
import org.springframework.web.reactive.function.client.WebClient
import org.stuvvion.management.credentials.api.CredentialDefinition
import org.stuvvion.management.mail.api.MailDeliveryException
import org.stuvvion.management.mail.api.model.EmailMessage
import org.stuvvion.management.mail.application.port.output.EmailProvider

/**
 * Resend over its HTTP API (`POST /emails`, https://resend.com/docs/api-reference/emails/send-email). Non-blocking WebClient,
 * so no extra SDK or thread pool is needed. The API key is read on every send from the credentials area (or RESEND_API_KEY).
 */
class ResendEmailProvider(private val web: WebClient, private val timeoutMs: Long = 10_000) : EmailProvider {
    private val log = LoggerFactory.getLogger(ResendEmailProvider::class.java)

    override val id = "resend"

    override val settings = listOf(
        CredentialDefinition(
            key = API_KEY, integration = "mail", label = "Resend: API key",
            description = "Clave de API de Resend con permiso de envío (Sending access) para el dominio verificado.",
            secret = true, bootstrapProperty = "management.mail.resend.api-key", envVar = "RESEND_API_KEY",
            pattern = Regex("^re_[A-Za-z0-9_-]{8,200}$"),
        ),
    )

    override fun isConfigured(config: Map<String, String?>) = !config[API_KEY].isNullOrBlank()

    override suspend fun send(message: EmailMessage, config: Map<String, String?>) {
        val key = config[API_KEY]?.takeIf { it.isNotBlank() } ?: throw MailDeliveryException("Resend API key is not configured")
        val body: JsonObject = buildJsonObject {
            put("from", message.from)
            putJsonArray("to") { message.to.forEach { add(JsonPrimitive(it)) } }
            put("subject", message.subject)
            put("text", message.text)
            message.html?.let { put("html", it) }
            message.replyTo?.let { put("reply_to", it) }
            putJsonArray("tags") { add(buildJsonObject { put("name", "category"); put("value", message.category.replace(Regex("[^A-Za-z0-9_-]"), "_").take(256)) }) }
        }
        val (status, text) = withTimeout(timeoutMs) {
            web.post().uri("/emails")
                .header("Authorization", "Bearer $key")
                .header("User-Agent", USER_AGENT)
                .apply { message.idempotencyKey?.let { header("Idempotency-Key", it.take(256)) } }
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body.toString())
                .exchangeToMono { r -> r.bodyToMono(String::class.java).defaultIfEmpty("").map { r.statusCode().value() to it } }
                .awaitSingle()
        }
        if (status !in 200..299) {
            // Only the status and Resend's error name are logged: never the key, the recipients or the body.
            val name = runCatching { (Json.parseToJsonElement(text).jsonObject["name"] as? JsonPrimitive)?.content }.getOrNull() ?: "unknown"
            log.warn("Resend rejected email '{}': HTTP {} ({})", message.category, status, name)
            throw MailDeliveryException("Resend rejected the email: HTTP $status ($name)")
        }
    }

    companion object {
        const val API_KEY = "resend.api_key"
        const val BASE_URL = "https://api.resend.com"
        private const val USER_AGENT = "stuvvion-management/1.0"
    }
}
