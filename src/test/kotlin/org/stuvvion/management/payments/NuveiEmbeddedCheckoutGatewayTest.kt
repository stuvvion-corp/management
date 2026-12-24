package org.stuvvion.management.payments

import java.time.Clock
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.web.reactive.function.client.ClientResponse
import org.springframework.web.reactive.function.client.WebClient
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiConfig
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiEmbeddedCheckoutGateway
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiHttp
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.ProviderPaymentStatus
import org.stuvvion.management.shared.domain.exception.PaymentProviderException
import reactor.core.publisher.Mono

class NuveiEmbeddedCheckoutGatewayTest {
    private val payment = Payment.open(UUID.randomUUID(), PaymentProvider.NUVEI, PaymentPurpose.INVOICE, UUID.randomUUID(), UUID.randomUUID(), 11500, "USD", "Plan", Instant.EPOCH)
    private val calls = mutableListOf<String>()
    private fun gateway(status: Int, body: String, base: String = "https://ccapi-stg.paymentez.com"): NuveiEmbeddedCheckoutGateway {
        val cfg = NuveiConfig("APP", "KEY", "https://l", base, java.math.BigDecimal(15), null, "https://portal/brand/stuvvion_logo.svg")
        val web = WebClient.builder().exchangeFunction { req ->
            calls += req.method().name() + " " + req.url().path
            Mono.just(ClientResponse.create(HttpStatus.valueOf(status)).body(body).build())
        }.build()
        return NuveiEmbeddedCheckoutGateway(NuveiHttp(web, cfg, Clock.systemUTC()), cfg)
    }

    @Test fun `creates the reference with the tax included in the amount`() = runTest {
        val gw = gateway(200, """{"checkout_url":"https://x","reference":"123"}""")
        assertEquals("123", gw.createReference(payment, "org", "a@b.com")); assertEquals(listOf("POST /v2/transaction/init_reference/"), calls)
        val body = gw.buildBody(payment, "org", "a@b.com")
        assertTrue("\"amount\":115.0" in body && "\"vat\":15.0" in body && "\"dev_reference\":\"${payment.id}\"" in body && "\"installments_type\":0" in body)
        assertTrue("\"conf\":{\"theme\":{\"logo\":\"https://portal/brand/stuvvion_logo.svg\",\"primary_color\":\"#18181b\"" in body)
        assertTrue(runCatching { gateway(500, "").createReference(payment, "org", "a@b.com") }.exceptionOrNull() is PaymentProviderException)
    }

    @Test fun `the environment follows the host where the reference exists`() {
        assertEquals("stg", gateway(200, "").environment); assertEquals("prod", gateway(200, "", "https://ccapi.paymentez.com").environment)
    }

    @Test fun `a transaction of another payment is never accepted`() = runTest {
        fun tx(ref: Any) = """{"transaction":{"status":"success","status_detail":3,"id":"RB-1","amount":115.0,"dev_reference":"$ref"}}"""
        assertEquals(ProviderPaymentStatus.Paid("RB-1", 11500, "USD"), gateway(200, tx(payment.id)).fetchTransaction(payment, "RB-1"))
        assertEquals(ProviderPaymentStatus.Open, gateway(200, tx(UUID.randomUUID())).fetchTransaction(payment, "RB-1"))
    }
}
