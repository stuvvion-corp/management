package org.stuvvion.management.payments

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.payments.api.PaymentSettlementListener
import org.stuvvion.management.payments.api.model.CheckoutRequest
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.api.model.PaymentSettlement
import org.stuvvion.management.payments.application.command.WebhookRequest
import org.stuvvion.management.payments.application.port.output.CheckoutGateway
import org.stuvvion.management.payments.application.port.output.PaymentRepository
import org.stuvvion.management.payments.application.port.output.WebhookParser
import org.stuvvion.management.payments.application.result.ProviderCheckout
import org.stuvvion.management.payments.application.result.WebhookResult
import org.stuvvion.management.payments.application.service.PaymentService
import org.stuvvion.management.payments.application.service.ReturnUrls
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.PaymentStatus
import org.stuvvion.management.payments.domain.model.ProviderEvent
import org.stuvvion.management.payments.domain.model.WebhookOutcome
import org.stuvvion.management.payments.domain.model.WebhookParse
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.PaymentProviderException
import org.stuvvion.management.support.PassThroughTx
import org.stuvvion.management.support.RecordingAudit

class PaymentServiceTest {
    private val clock = Clock.fixed(Instant.parse("2026-11-16T12:00:00Z"), ZoneOffset.UTC)
    private val org = UUID.randomUUID()
    private val ref = UUID.randomUUID()

    private class Repo : PaymentRepository {
        val rows = mutableMapOf<UUID, Payment>()
        override suspend fun insert(payment: Payment): Payment {
            if (rows.values.any { it.purpose == payment.purpose && it.referenceId == payment.referenceId && it.isOpen }) throw ConflictException("open")
            rows[payment.id] = payment; return payment
        }
        override suspend fun findById(id: UUID) = rows[id]
        override suspend fun hasRefundable(purpose: org.stuvvion.management.payments.api.model.PaymentPurpose, referenceId: java.util.UUID, since: java.time.Instant) = false
        override suspend fun findOpen(purpose: PaymentPurpose, referenceId: UUID) = rows.values.firstOrNull { it.purpose == purpose && it.referenceId == referenceId && it.isOpen }
        override suspend fun update(payment: Payment, expectedVersion: Long): Payment? {
            if (rows[payment.id]?.version != expectedVersion) return null
            return payment.copy(version = expectedVersion + 1).also { rows[it.id] = it }
        }
        override suspend fun markNotified(id: UUID, now: Instant): Boolean { rows[id] = rows.getValue(id).copy(notifiedAt = now); return true }
        override suspend fun markReceiptSent(id: UUID, now: Instant): Boolean { rows[id] = rows.getValue(id).copy(receiptSentAt = now); return true }
        override suspend fun listReceiptPending(settledBefore: Instant, limit: Int) = rows.values.filter { it.status == PaymentStatus.SUCCEEDED && it.payerEmail != null && it.receiptSentAt == null }
        override suspend fun listUnnotified(finalBefore: Instant, limit: Int) = rows.values.filter { !it.isOpen && it.notifiedAt == null }
        override suspend fun listStalePending(createdBefore: Instant, limit: Int) = rows.values.filter { it.isOpen && it.createdAt < createdBefore }
        override suspend fun list(query: org.stuvvion.management.payments.application.query.ListPaymentsQuery) = rows.values.toList()
    }

    private class FakeGateway(override val provider: PaymentProvider, var fail: Boolean = false) : CheckoutGateway {
        var calls = 0
        override suspend fun createCheckout(payment: Payment, successUrl: String, cancelUrl: String, payerEmail: String?, expiresAt: Instant): ProviderCheckout {
            calls++; if (fail) throw PaymentProviderException("down")
            return ProviderCheckout("sess-$calls", "https://pay.example/${payment.id}")
        }
    }

    /** El "proveedor" simulado devuelve el evento que se le programe, sin firma. */
    private class FakeParser(override val provider: PaymentProvider) : WebhookParser {
        var next: WebhookParse = WebhookParse.Ignored
        override fun parse(request: WebhookRequest) = next
    }

    private class Listener : PaymentSettlementListener {
        val seen = mutableListOf<PaymentSettlement>(); var failOnce = false
        override suspend fun onSettled(settlement: PaymentSettlement) { if (failOnce) { failOnce = false; error("boom") }; seen += settlement }
    }

    private suspend inline fun <reified T : Throwable> failsWith(block: () -> Unit) {
        try { block() } catch (e: Throwable) { if (e is T) return; throw e }
        throw AssertionError("expected " + T::class.simpleName)
    }

    private val repo = Repo(); private val audit = RecordingAudit()
    private val stripe = FakeGateway(PaymentProvider.STRIPE); private val parser = FakeParser(PaymentProvider.STRIPE); private val listener = Listener()
    private val service = PaymentService(repo, listOf(stripe), listOf(parser), listOf(listener), PaymentProvider.STRIPE, ReturnUrls("https://a/ok", "https://a/no"),
        Duration.ofHours(1), audit, PassThroughTx, clock)

    private fun request(amount: Long = 1500, provider: String? = null) =
        CheckoutRequest(PaymentPurpose.INVOICE, ref, org, amount, "USD", "Invoice 2026-10", provider = provider)
    private val hook = WebhookRequest(emptyMap(), emptyMap(), "")
    private fun event(outcome: WebhookOutcome, id: UUID, amount: Long? = 1500) = WebhookParse.Verified(ProviderEvent(id, outcome, "pi_1", amount, "USD"))

    @Test fun `checkout is idempotent per reference and returns the same link`() = runTest {
        val a = service.startCheckout(request()); val b = service.startCheckout(request())
        assertEquals(a, b); assertEquals(1, stripe.calls); assertEquals(1, repo.rows.size)
    }

    @Test fun `a different amount for the same open reference is a conflict, a disabled provider is rejected`() = runTest {
        service.startCheckout(request())
        failsWith<ConflictException> { service.startCheckout(request(amount = 999)) }
        failsWith<InvalidInputException> { service.startCheckout(request(provider = "NUVEI")) }
        failsWith<InvalidInputException> { service.startCheckout(request(amount = 0)) }
    }

    @Test fun `provider failure cancels the attempt so a retry can start again`() = runTest {
        stripe.fail = true
        failsWith<PaymentProviderException> { service.startCheckout(request()) }
        assertEquals(PaymentStatus.CANCELLED, repo.rows.values.single().status)
        assertTrue(listener.seen.isEmpty())
        stripe.fail = false
        assertNotNull(service.startCheckout(request()).checkoutUrl)
    }

    @Test fun `verified success settles once and notifies the listener once, even on provider retries`() = runTest {
        val id = service.startCheckout(request()).paymentId
        parser.next = event(WebhookOutcome.SUCCEEDED, id)
        assertEquals(WebhookResult.PROCESSED, service.process(PaymentProvider.STRIPE, hook))
        assertEquals(WebhookResult.PROCESSED, service.process(PaymentProvider.STRIPE, hook))
        assertEquals(PaymentStatus.SUCCEEDED, repo.rows.getValue(id).status)
        val s = listener.seen.single(); assertTrue(s.succeeded); assertEquals(ref, s.referenceId); assertEquals("stripe:pi_1", s.reference)
    }

    @Test fun `a failing listener is retried by the scheduler path and the payment is not lost`() = runTest {
        val id = service.startCheckout(request()).paymentId
        parser.next = event(WebhookOutcome.SUCCEEDED, id); listener.failOnce = true
        failsWith<IllegalStateException> { service.process(PaymentProvider.STRIPE, hook) }
        assertEquals(PaymentStatus.SUCCEEDED, repo.rows.getValue(id).status); assertTrue(listener.seen.isEmpty())
        assertEquals(1, service.retry()); assertEquals(1, listener.seen.size)
        assertEquals(0, service.retry())
    }

    private class Receipts(var fail: Boolean = false) : org.stuvvion.management.payments.application.port.output.PaymentReceiptSender {
        val sent = mutableListOf<Payment>()
        override suspend fun send(payment: Payment): Boolean { if (fail) throw IllegalStateException("smtp down"); sent += payment; return true }
    }

    @Test fun `receipt carries the authorization code, is sent once and retried when mail fails`() = runTest {
        val receipts = Receipts(fail = true)
        val svc = PaymentService(repo, listOf(stripe), listOf(parser), listOf(listener), PaymentProvider.STRIPE, ReturnUrls("https://a/ok", "https://a/no"),
            Duration.ofHours(1), audit, PassThroughTx, clock, receipts)
        val id = svc.startCheckout(request().copy(payerEmail = "cliente@acme.com")).paymentId
        parser.next = WebhookParse.Verified(ProviderEvent(id, WebhookOutcome.SUCCEEDED, "RB-1", 1500, "USD", "615246"))
        assertEquals(WebhookResult.PROCESSED, svc.process(PaymentProvider.STRIPE, hook)) // el fallo de correo NO rechaza el webhook
        val saved = repo.rows.getValue(id)
        assertEquals("615246", saved.authorizationCode); assertEquals("cliente@acme.com", saved.payerEmail); assertNull(saved.receiptSentAt)
        receipts.fail = false
        svc.retry()
        assertEquals(1, receipts.sent.size); assertNotNull(repo.rows.getValue(id).receiptSentAt)
        assertEquals(WebhookResult.PROCESSED, svc.process(PaymentProvider.STRIPE, hook)) // reintento del proveedor
        svc.retry(); assertEquals(1, receipts.sent.size) // nunca se duplica
    }

    @Test fun `amount mismatch never settles and is audited as failure`() = runTest {
        val id = service.startCheckout(request()).paymentId
        parser.next = event(WebhookOutcome.SUCCEEDED, id, amount = 1)
        assertEquals(WebhookResult.IGNORED, service.process(PaymentProvider.STRIPE, hook))
        assertEquals(PaymentStatus.PENDING, repo.rows.getValue(id).status)
        assertTrue(audit.records.any { it.action == "payment.amount_mismatch" && it.outcome == AuditOutcome.FAILURE })
    }

    @Test fun `declined attempt keeps the payment open, expiry closes it and notifies failure`() = runTest {
        val id = service.startCheckout(request()).paymentId
        parser.next = event(WebhookOutcome.DECLINED, id)
        assertEquals(WebhookResult.IGNORED, service.process(PaymentProvider.STRIPE, hook)); assertTrue(repo.rows.getValue(id).isOpen)
        parser.next = event(WebhookOutcome.EXPIRED, id)
        assertEquals(WebhookResult.PROCESSED, service.process(PaymentProvider.STRIPE, hook))
        assertEquals(false, listener.seen.single().succeeded)
    }

    @Test fun `late success after expiry is flagged for reconciliation and does not notify success`() = runTest {
        val id = service.startCheckout(request()).paymentId
        parser.next = event(WebhookOutcome.EXPIRED, id); service.process(PaymentProvider.STRIPE, hook)
        parser.next = event(WebhookOutcome.SUCCEEDED, id); service.process(PaymentProvider.STRIPE, hook)
        assertTrue(audit.records.any { it.action == "payment.late_success" && it.outcome == AuditOutcome.FAILURE })
        assertEquals(1, listener.seen.size); assertEquals(false, listener.seen.single().succeeded)
    }

    @Test fun `rejected signature and unknown payment are not processed`() = runTest {
        parser.next = WebhookParse.Rejected
        assertEquals(WebhookResult.REJECTED, service.process(PaymentProvider.STRIPE, hook))
        parser.next = event(WebhookOutcome.SUCCEEDED, UUID.randomUUID())
        assertEquals(WebhookResult.IGNORED, service.process(PaymentProvider.STRIPE, hook))
        assertEquals(WebhookResult.IGNORED, service.process(PaymentProvider.NUVEI, hook)) // proveedor no habilitado
    }
}
