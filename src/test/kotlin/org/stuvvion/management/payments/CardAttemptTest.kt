package org.stuvvion.management.payments

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.stuvvion.management.payments.api.model.CardPaymentRequest
import org.stuvvion.management.payments.api.model.CheckoutRequest
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.application.port.output.CardChargeGateway
import org.stuvvion.management.payments.application.port.output.CheckoutGateway
import org.stuvvion.management.payments.application.port.output.PaymentRepository
import org.stuvvion.management.payments.application.query.ListPaymentsQuery
import org.stuvvion.management.payments.application.result.CardChargeResult
import org.stuvvion.management.payments.application.result.ProviderCheckout
import org.stuvvion.management.payments.application.service.PaymentService
import org.stuvvion.management.payments.application.service.ReturnUrls
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.PaymentStatus
import org.stuvvion.management.payments.domain.model.ProviderEvent
import org.stuvvion.management.payments.domain.model.WebhookOutcome
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.PaymentNotSentException
import org.stuvvion.management.shared.domain.exception.PaymentProviderException
import org.stuvvion.management.support.PassThroughTx
import org.stuvvion.management.support.RecordingAudit

/** Nuvei no tiene clave de idempotencia: un intento con tarjeta sin resultado definitivo nunca se repite. */
class CardAttemptTest {
    private var now = Instant.parse("2026-12-23T12:00:00Z")
    private val clock = object : Clock() {
        override fun instant() = now
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
    }

    private class Repo : PaymentRepository {
        var row: Payment? = null
        override suspend fun insert(payment: Payment): Payment { if (row?.isOpen == true) throw ConflictException("open"); row = payment; return payment }
        override suspend fun findById(id: UUID) = row?.takeIf { it.id == id }
        override suspend fun hasRefundable(purpose: org.stuvvion.management.payments.api.model.PaymentPurpose, referenceId: java.util.UUID, since: java.time.Instant) = false
        override suspend fun findOpen(purpose: PaymentPurpose, referenceId: UUID) = row?.takeIf { it.isOpen }
        override suspend fun update(payment: Payment, expectedVersion: Long): Payment? =
            if (row?.version != expectedVersion) null else payment.copy(version = expectedVersion + 1).also { row = it }
        override suspend fun markNotified(id: UUID, now: Instant) = true
        override suspend fun listUnnotified(finalBefore: Instant, limit: Int) = emptyList<Payment>()
        override suspend fun listStalePending(createdBefore: Instant, limit: Int) = emptyList<Payment>()
        override suspend fun markReceiptSent(id: UUID, now: Instant) = true
        override suspend fun listReceiptPending(settledBefore: Instant, limit: Int) = emptyList<Payment>()
        override suspend fun list(query: ListPaymentsQuery) = emptyList<Payment>()
    }

    private class Card(var reply: () -> CardChargeResult) : CardChargeGateway {
        override val provider = PaymentProvider.NUVEI
        var calls = 0
        override suspend fun charge(payment: Payment, cardToken: String, userId: String, payerEmail: String): CardChargeResult { calls++; return reply() }
    }

    private object Link : CheckoutGateway {
        override val provider = PaymentProvider.NUVEI
        override suspend fun createCheckout(payment: Payment, successUrl: String, cancelUrl: String, payerEmail: String?, expiresAt: Instant) =
            ProviderCheckout("ltp-1", "https://pay.example/1")
    }

    private val repo = Repo(); private val audit = RecordingAudit()
    private val approved = CardChargeResult(WebhookOutcome.SUCCEEDED, "RB-1", "123456", 1500, null)
    private val declined = CardChargeResult(WebhookOutcome.DECLINED, "RB-1", null, null, "declined")
    private val review = CardChargeResult(null, "RB-1", null, null, "pending", awaitingResult = true)
    private val card = Card { approved }
    private val service = PaymentService(repo, listOf(Link), emptyList(), emptyList(), PaymentProvider.NUVEI, ReturnUrls("https://a/ok", "https://a/no"),
        Duration.ofHours(1), audit, PassThroughTx, clock, null, listOf(card))
    private val org = UUID.randomUUID(); private val ref = UUID.randomUUID()

    private suspend fun pay() = service.startCardPayment(CardPaymentRequest(PaymentPurpose.INVOICE, ref, org, 1500, "USD", "Invoice", "a@b.com", "tok", "user-1"))
    private suspend fun link() = service.startCheckout(CheckoutRequest(PaymentPurpose.INVOICE, ref, org, 1500, "USD", "Invoice", "a@b.com"))
    private suspend fun webhook(outcome: WebhookOutcome, reference: String = "RB-1") =
        service.apply(PaymentProvider.NUVEI, ProviderEvent(repo.row!!.id, outcome, reference, 1500, null))

    private suspend inline fun <reified T : Throwable> failsWith(block: () -> Unit) {
        try { block() } catch (e: Throwable) { if (e is T) return; throw e }
        throw AssertionError("expected " + T::class.simpleName)
    }

    @Test fun `after an unknown result a second click does not charge again and the webhook settles it`() = runTest {
        card.reply = { throw PaymentProviderException("nuvei_unreachable") }
        failsWith<PaymentProviderException> { pay() }
        card.reply = { approved }
        failsWith<ConflictException> { pay() }
        failsWith<ConflictException> { link() } // tampoco por el enlace
        assertEquals(1, card.calls)
        webhook(WebhookOutcome.SUCCEEDED)
        assertEquals(PaymentStatus.SUCCEEDED, repo.row!!.status)
    }

    @Test fun `a payment in review blocks another attempt until the provider declines it`() = runTest {
        card.reply = { review }
        assertEquals("PENDING", pay().status); assertEquals("RB-1", repo.row!!.cardAttemptReference)
        failsWith<ConflictException> { pay() }
        webhook(WebhookOutcome.DECLINED, "OTRA"); failsWith<ConflictException> { pay() } // rechazo de otra transacción
        webhook(WebhookOutcome.DECLINED)
        card.reply = { approved }
        assertEquals("SUCCEEDED", pay().status); assertEquals(2, card.calls)
    }

    @Test fun `declined, unsent and 3DS attempts can be retried right away or paid with the link`() = runTest {
        card.reply = { declined }; assertEquals("DECLINED", pay().status)
        card.reply = { throw PaymentNotSentException("down") }; failsWith<PaymentNotSentException> { pay() }
        card.reply = { review.copy(awaitingResult = false, message = "3ds_challenge_required") }; assertEquals("PENDING", pay().status)
        assertNotNull(link().checkoutUrl); assertEquals(3, card.calls)
    }

    @Test fun `an expired link does not close a payment whose card attempt is unresolved`() = runTest {
        link(); card.reply = { review }; pay()
        failsWith<ConflictException> { webhook(WebhookOutcome.EXPIRED, "LTP") }
        assertTrue(repo.row!!.isOpen)
    }

    @Test fun `without news the attempt is released after 48 hours`() = runTest {
        card.reply = { throw PaymentProviderException("nuvei_unreachable") }; failsWith<PaymentProviderException> { pay() }
        card.reply = { approved }
        now = now.plus(Duration.ofHours(47)); failsWith<ConflictException> { pay() }
        now = now.plus(Duration.ofHours(1)); assertEquals("SUCCEEDED", pay().status)
    }

    @Test fun `a second approved transaction for a paid item is flagged once per reference`() = runTest {
        pay(); webhook(WebhookOutcome.SUCCEEDED)
        assertTrue(audit.records.none { it.action == "payment.duplicate_success" })
        webhook(WebhookOutcome.SUCCEEDED, "RB-2")
        assertEquals(1, audit.records.count { it.action == "payment.duplicate_success" })
    }
}
