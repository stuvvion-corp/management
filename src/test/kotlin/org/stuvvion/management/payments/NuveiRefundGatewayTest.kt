package org.stuvvion.management.payments

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.reactive.function.client.ClientResponse
import org.springframework.web.reactive.function.client.WebClient
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiConfig
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiHttp
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiRefundGateway
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.PaymentStatus
import org.stuvvion.management.payments.domain.model.Refund
import org.stuvvion.management.payments.domain.model.RefundOutcome
import org.stuvvion.management.shared.domain.exception.PaymentProviderException
import reactor.core.publisher.Mono

/** El reembolso de Paymentez no tiene idempotencia: la seguridad ante cortes de red sale de consultar el estado antes y después del POST. */
class NuveiRefundGatewayTest {
    private val now = Instant.parse("2026-12-19T12:00:00Z")
    private val cfg = NuveiConfig("APP", "KEY", "https://l", "https://c", java.math.BigDecimal(15), null)

    private class Script(val lookups: ArrayDeque<String>, var post: () -> Pair<Int, String>) {
        val calls = mutableListOf<String>()
    }

    private fun gateway(s: Script): NuveiRefundGateway {
        val web = WebClient.builder().exchangeFunction { req ->
            s.calls += req.method().name() + " " + req.url().path
            val (status, body) = if (req.method().name() == "GET") (200 to s.lookups.removeFirst()) else s.post()
            Mono.just(ClientResponse.create(HttpStatus.valueOf(status)).header("Content-Type", MediaType.APPLICATION_JSON_VALUE).body(body).build())
        }.build()
        return NuveiRefundGateway(NuveiHttp(web, cfg, Clock.fixed(now, ZoneOffset.UTC)), cfg)
    }

    private fun tx(status: String, detail: Int) = """{"transaction":{"status":"$status","status_detail":$detail,"id":"RB-1"}}"""
    private val paid = tx("success", 3)
    private val refunded = tx("cancelled", 7)
    private val payment = Payment.open(UUID.randomUUID(), PaymentProvider.NUVEI, PaymentPurpose.INVOICE, UUID.randomUUID(), UUID.randomUUID(), 1500, "USD", "Plan", now)
        .copy(status = PaymentStatus.SUCCEEDED, providerReference = "RB-1")
    private fun refund(amount: Long = 1500) = Refund.request(UUID.randomUUID(), payment, amount, "motivo", "key-12345678", "admin", UUID.randomUUID(), now)

    @Test fun `full refund checks the state, posts once and succeeds`() = runTest {
        val s = Script(ArrayDeque(listOf(paid)), { 200 to """{"status":"success","detail":"Completed"}""" })
        val r = gateway(s).refund(payment, refund())
        assertEquals(RefundOutcome.SUCCEEDED, r.outcome); assertEquals("RB-1", r.providerRefundId)
        assertEquals(listOf("GET /v2/transaction/RB-1/", "POST /v2/transaction/refund/"), s.calls)
    }

    @Test fun `already refunded at the provider never posts again`() = runTest {
        val s = Script(ArrayDeque(listOf(refunded)), { error("must not post") })
        assertEquals(RefundOutcome.SUCCEEDED, gateway(s).refund(payment, refund()).outcome); assertEquals(1, s.calls.size)
    }

    @Test fun `lost response after the post is recovered by querying the state`() = runTest {
        val s = Script(ArrayDeque(listOf(paid, refunded)), { 503 to "" })
        assertEquals(RefundOutcome.SUCCEEDED, gateway(s).refund(payment, refund()).outcome)
    }

    @Test fun `unknown outcome stays pending with the transaction id so the reconciler can resolve it`() = runTest {
        val s = Script(ArrayDeque(listOf(paid, paid)), { 503 to "" })
        val r = gateway(s).refund(payment, refund())
        assertEquals(RefundOutcome.PENDING, r.outcome); assertEquals("RB-1", r.providerRefundId)
        assertEquals(RefundOutcome.SUCCEEDED, gateway(Script(ArrayDeque(listOf(refunded)), { error("no") })).fetchRefund("RB-1").outcome)
        assertEquals(RefundOutcome.FAILED, gateway(Script(ArrayDeque(listOf(paid)), { error("no") })).fetchRefund("RB-1").outcome) // nunca se aplicó: se pide otro
        assertEquals(RefundOutcome.PENDING, gateway(Script(ArrayDeque(listOf(tx("pending", 0))), { error("no") })).fetchRefund("RB-1").outcome)
    }

    @Test fun `partial refunds, unpaid transactions and provider rejections are definitive failures`() = runTest {
        assertEquals("partial_refund_not_supported", gateway(Script(ArrayDeque(), { error("no") })).refund(payment, refund(500)).failureReason)
        assertEquals(RefundOutcome.FAILED, gateway(Script(ArrayDeque(listOf(tx("pending", 0))), { error("no") })).refund(payment, refund()).outcome)
        val rejected = gateway(Script(ArrayDeque(listOf(paid, paid)), { 200 to """{"status":"failure","detail":"Refund could not be process"}""" })).refund(payment, refund())
        assertEquals(RefundOutcome.FAILED, rejected.outcome); assertTrue(rejected.failureReason!!.startsWith("Refund could not"))
    }

    @Test fun `a lookup that cannot be read is an error, not a guess`() = runTest {
        val s = Script(ArrayDeque(listOf("{}")), { error("no") })
        try { gateway(s).refund(payment, refund()); throw AssertionError("expected provider error") } catch (_: PaymentProviderException) { }
    }
}
