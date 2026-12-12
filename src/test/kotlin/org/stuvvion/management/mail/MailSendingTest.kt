package org.stuvvion.management.mail

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.springframework.http.HttpStatus
import org.springframework.web.reactive.function.client.ClientRequest
import org.springframework.web.reactive.function.client.ClientResponse
import org.springframework.web.reactive.function.client.WebClient
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.credentials.api.CredentialDefinition
import org.stuvvion.management.credentials.api.CredentialResolver
import org.stuvvion.management.mail.adapter.output.disabled.DisabledEmailProvider
import org.stuvvion.management.mail.adapter.output.resend.ResendEmailProvider
import org.stuvvion.management.mail.api.MailDeliveryException
import org.stuvvion.management.mail.api.model.EmailMessage
import org.stuvvion.management.mail.application.port.output.EmailProvider
import org.stuvvion.management.mail.application.service.MailCredentialDefinitions
import org.stuvvion.management.mail.application.service.RoutingMailSender
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.support.RecordingAudit
import reactor.core.publisher.Mono

private class RecordingProvider(override val id: String, private val requiredKey: String) : EmailProvider {
    val sent = mutableListOf<Pair<EmailMessage, Map<String, String?>>>()
    override val settings = listOf(CredentialDefinition(requiredKey, "mail", id, secret = true))
    override fun isConfigured(config: Map<String, String?>) = !config[requiredKey].isNullOrBlank()
    override suspend fun send(message: EmailMessage, config: Map<String, String?>) { sent += message to config }
}

class MailSendingTest {
    private val values = mutableMapOf<String, String>()
    private val resolver = CredentialResolver { values[it] }
    private val primary = RecordingProvider("resend", "resend.api_key")
    private val fallback = RecordingProvider("smtp", "smtp.host")
    private val audit = RecordingAudit()
    private val sender = RoutingMailSender(listOf(primary, fallback, DisabledEmailProvider()), resolver, audit, "no-reply@stuvvion.com")
    private val message = EmailMessage("no-reply@stuvvion.com", listOf("a@b.com"), "Hola", "Texto", category = "test")

    @Test
    fun `explicit provider wins and receives only its own settings`() = runTest {
        values["mail.provider"] = "smtp"; values["smtp.host"] = "smtp.example.com"; values["resend.api_key"] = "re_x"
        sender.send(message)
        assertEquals(1, fallback.sent.size); assertTrue(primary.sent.isEmpty())
        assertEquals(mapOf("smtp.host" to "smtp.example.com"), fallback.sent.single().second)
    }

    @Test
    fun `without mail provider the first configured provider is used`() = runTest {
        values["smtp.host"] = "smtp.example.com"
        sender.send(message)
        assertEquals(1, fallback.sent.size)
        values["resend.api_key"] = "re_x"
        sender.send(message)
        assertEquals(1, primary.sent.size)
    }

    @Test
    fun `nothing configured means disabled, unknown provider fails`() = runTest {
        sender.send(message) // logs a warning, does not throw
        values["mail.provider"] = "sendgrid"
        assertFailsWith<MailDeliveryException> { sender.send(message) }
    }

    @Test
    fun `test email is audited with the provider and only the recipient domain`() = runTest {
        values["resend.api_key"] = "re_x"
        assertEquals("resend", sender.sendTest(Actor("admin-1", ActorType.PLATFORM_USER), "ops@stuvvion.com"))
        val r = audit.records.single()
        assertEquals("mail.test", r.action); assertEquals("resend", r.targetId); assertEquals(AuditOutcome.SUCCESS, r.outcome)
        assertEquals(mapOf("recipientDomain" to "stuvvion.com"), r.metadata)
    }

    @Test
    fun `credential catalogue exposes mail provider and every provider setting`() {
        val keys = MailCredentialDefinitions(listOf(primary, fallback, DisabledEmailProvider())).definitions().map { it.key }
        assertEquals(listOf("mail.provider", "resend.api_key", "smtp.host"), keys)
    }

    @Test
    fun `resend provider calls the emails endpoint with bearer key and maps errors`() = runTest {
        val requests = mutableListOf<ClientRequest>()
        var status = HttpStatus.OK
        val web = WebClient.builder().baseUrl("https://api.resend.test").exchangeFunction { req ->
            requests += req
            Mono.just(ClientResponse.create(status).header("Content-Type", "application/json")
                .body(if (status.is2xxSuccessful) """{"id":"e1"}""" else """{"name":"validation_error","message":"x"}""").build())
        }.build()
        val resend = ResendEmailProvider(web)
        resend.send(message.copy(idempotencyKey = "idem-1"), mapOf(ResendEmailProvider.API_KEY to "re_test_key_123"))
        val req = requests.single()
        assertEquals("https://api.resend.test/emails", req.url().toString())
        assertEquals("Bearer re_test_key_123", req.headers().getFirst("Authorization"))
        assertEquals("idem-1", req.headers().getFirst("Idempotency-Key"))

        status = HttpStatus.UNPROCESSABLE_ENTITY
        val e = assertFailsWith<MailDeliveryException> { resend.send(message, mapOf(ResendEmailProvider.API_KEY to "re_test_key_123")) }
        assertTrue(e.message!!.contains("422") && e.message!!.contains("validation_error"))
        assertFailsWith<MailDeliveryException> { resend.send(message, emptyMap()) }
    }
}
