package org.stuvvion.management.payments

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.web.reactive.function.client.WebClient
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiCardChargeGateway
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiConfig
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiHttp
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiPaymentStatusGateway
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.api.model.ThreeDsAction
import org.stuvvion.management.payments.api.model.ThreeDsBrowser
import org.stuvvion.management.payments.api.model.ThreeDsStep
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.ProviderPaymentStatus
import org.stuvvion.management.payments.domain.model.WebhookOutcome
import org.stuvvion.management.shared.domain.exception.PaymentNotSentException
import org.stuvvion.management.shared.domain.exception.PaymentProviderException

class NuveiCardChargeGatewayTest {
    private val cfg = NuveiConfig("APP", "KEY", "https://l", "https://c", java.math.BigDecimal(15), null)
    private val gw = NuveiCardChargeGateway(NuveiHttp(WebClient.create(), cfg, Clock.fixed(Instant.parse("2026-12-21T12:00:00Z"), ZoneOffset.UTC)), cfg)
    private val payment = Payment.open(java.util.UUID.randomUUID(), PaymentProvider.NUVEI, PaymentPurpose.INVOICE, java.util.UUID.randomUUID(),
        java.util.UUID.randomUUID(), 11500, "USD", "STUVVION", Instant.parse("2026-12-21T12:00:00Z"))

    @Test fun `aprobado con status_detail 3`() {
        val r = gw.parse(200, """{"transaction":{"status":"success","status_detail":3,"id":"RB-1","authorization_code":"123456","amount":115.0}}""")
        assertEquals(WebhookOutcome.SUCCEEDED, r.outcome); assertEquals("RB-1", r.providerReference); assertEquals(11500L, r.amountMinor)
    }

    @Test fun `rechazado con status failure`() {
        assertEquals(WebhookOutcome.DECLINED, gw.parse(200, """{"transaction":{"status":"failure","status_detail":9,"id":"RB-2","message":"Rechazada"}}""").outcome)
    }

    @Test fun `reto 3DS queda pendiente`() {
        val r = gw.parse(200, """{"transaction":{"status":"pending","status_detail":35,"id":"RB-3"}}""")
        assertNull(r.outcome); assertEquals("3ds_challenge_required", r.message); assertEquals(false, r.awaitingResult) // nadie puede completarlo: se puede reintentar
    }

    @Test fun `en revision queda a la espera del resultado`() {
        val r = gw.parse(200, """{"transaction":{"status":"pending","status_detail":1,"id":"RB-4"}}""")
        assertNull(r.outcome); assertEquals("RB-4", r.providerReference); assertTrue(r.awaitingResult)
    }

    @Test fun `con el titular presente pide 3DS y sin el no`() {
        val with = gw.buildBody(payment, "tok", "u1", "a@b.com", browser)
        assertTrue("\"term_url\":\"https://api/3ds-return\"" in with && "\"process_anyway\":false" in with && "\"browser_info\"" in with)
        assertTrue("extra_params" !in gw.buildBody(payment, "tok", "u1", "a@b.com"))
    }

    @Test fun `reconocer el navegador y el reto devuelven lo que hay que mostrar, OTP no se puede completar`() {
        fun reply(detail: Int, field: String) = gw.parse(200, """{"transaction":{"status":"pending","status_detail":$detail,"id":"RB-5"},"3ds":{"browser_response":{"$field":"<form>x</form>"}}}""")
        assertEquals(ThreeDsAction(ThreeDsStep.METHOD, "<form>x</form>"), reply(35, "hidden_iframe").threeDs)
        assertEquals(ThreeDsAction(ThreeDsStep.CHALLENGE, "<form>x</form>"), reply(36, "challenge_request").threeDs)
        val otp = gw.parse(200, """{"transaction":{"status":"pending","status_detail":31,"id":"RB-6"}}""")
        assertNull(otp.threeDs); assertEquals(false, otp.awaitingResult); assertEquals("otp_required", otp.message)
    }

    @Test fun `verify manda el paso y el cres, y un error sin transaccion no se toma por rechazo`() = runTest {
        assertTrue("\"type\":\"AUTHENTICATION_CONTINUE\",\"value\":\"\"" in gw.buildVerifyBody("RB-5", "u1", ThreeDsStep.METHOD, null))
        assertTrue("\"type\":\"BY_CRES\",\"value\":\"abc\"" in gw.buildVerifyBody("RB-5", "u1", ThreeDsStep.CHALLENGE, "abc"))
        val web = WebClient.builder().exchangeFunction { reactor.core.publisher.Mono.just(org.springframework.web.reactive.function.client.ClientResponse
            .create(org.springframework.http.HttpStatus.BAD_REQUEST).body("""{"error":{"type":"x"}}""").build()) }.build()
        val failing = NuveiCardChargeGateway(NuveiHttp(web, cfg, Clock.systemUTC()), cfg)
        val e = runCatching { failing.continueAuthentication(payment.copy(cardAttemptReference = "RB-5"), "u1", ThreeDsStep.CHALLENGE, "abc") }.exceptionOrNull()
        assertTrue(e is PaymentProviderException)
    }

    private val browser = ThreeDsBrowser("https://api/3ds-return", "10.0.0.1", "es-EC", false, 24, 900, 1440, 300, "UA", "*/*")

    @Test fun `sin conexion la peticion no salio y se distingue de un resultado desconocido`() {
        val port = java.net.ServerSocket(0).use { it.localPort } // puerto libre: conexión rechazada
        val down = NuveiConfig("APP", "KEY", "https://l", "http://127.0.0.1:$port", java.math.BigDecimal(15), null)
        val offline = NuveiCardChargeGateway(NuveiHttp(WebClient.create(), down, Clock.systemUTC()), down)
        assertThrows(PaymentNotSentException::class.java) { runBlocking { offline.charge(payment, "tok", "org-1", "a@b.com") } }
    }

    @Test fun `la consulta de estado distingue aprobado, rechazado y en revision`() {
                assertEquals(ProviderPaymentStatus.Paid("RB-1", 11500, "USD", "123456"),
            NuveiPaymentStatusGateway.parse("RB-1", """{"transaction":{"status":"success","status_detail":3,"id":"RB-1","authorization_code":"123456","amount":115.0}}"""))
        assertEquals(ProviderPaymentStatus.Declined("RB-1"), NuveiPaymentStatusGateway.parse("RB-1", """{"transaction":{"status":"failure","status_detail":9}}"""))
        assertEquals(ProviderPaymentStatus.Open, NuveiPaymentStatusGateway.parse("RB-1", """{"transaction":{"status":"pending","status_detail":1}}"""))
        assertThrows(PaymentProviderException::class.java) { NuveiPaymentStatusGateway.parse("RB-1", """{"transaction":{"status":"success","status_detail":3}}""") } // sin importe
        assertEquals(false, NuveiPaymentStatusGateway(NuveiHttp(WebClient.create(), cfg, Clock.systemUTC()), cfg).supports(payment))
    }

    @Test fun `error 4xx sin transaccion se rechaza y 5xx es fallo del proveedor`() {
        assertEquals(WebhookOutcome.DECLINED, gw.parse(400, """{"error":{"type":"Card not found"}}""").outcome)
        assertThrows(PaymentProviderException::class.java) { gw.parse(502, "bad gateway") }
    }

    @Test fun `el cuerpo lleva token, referencia e IVA y nunca datos de tarjeta`() {
        val body = gw.buildBody(payment, "tok_abc", "org-1", "a@b.com")
        assertTrue(body.contains("\"token\":\"tok_abc\"")); assertTrue(body.contains(payment.id.toString())); assertTrue(body.contains("\"vat\":15.0"))
        assertTrue(!body.contains("number") && !body.contains("cvc"))
    }

    @Test fun `reads the visible data of a saved card from the list`() {
        val body = """{"cards":[{"token":"9","type":"mc","number":"4444","expiry_month":"1","expiry_year":"2030"},{"token":"7","type":"vi","number":"1111","expiry_month":"11","expiry_year":"2027"}]}"""
        val card = gw.parseCard(body, "7")!!
        assertEquals(listOf("vi", "1111", "11/2027"), listOf(card.brand, card.last4, card.expiry))
        assertEquals(null, gw.parseCard(body, "8")); assertEquals(null, gw.parseCard("oops", "7"))
    }
}
