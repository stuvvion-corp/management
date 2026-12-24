package org.stuvvion.management.payments

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.stuvvion.management.approvals.api.ApprovalApi
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.application.command.RefundPaymentCommand
import org.stuvvion.management.payments.application.port.input.ApplyProviderEvent
import org.stuvvion.management.payments.application.port.output.PaymentRepository
import org.stuvvion.management.payments.application.port.output.PaymentStatusGateway
import org.stuvvion.management.payments.application.port.output.RefundGateway
import org.stuvvion.management.payments.application.port.output.RefundRepository
import org.stuvvion.management.payments.application.query.ListPaymentsQuery
import org.stuvvion.management.payments.application.result.WebhookResult
import org.stuvvion.management.payments.application.service.PaymentReconciliationService
import org.stuvvion.management.payments.application.service.PaymentRefundService
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.PaymentStatus
import org.stuvvion.management.payments.domain.model.ProviderEvent
import org.stuvvion.management.payments.domain.model.ProviderPaymentStatus
import org.stuvvion.management.payments.domain.model.ProviderRefundResult
import org.stuvvion.management.payments.domain.model.Refund
import org.stuvvion.management.payments.domain.model.RefundOutcome
import org.stuvvion.management.payments.domain.model.RefundStatus
import org.stuvvion.management.payments.domain.model.WebhookOutcome
import org.stuvvion.management.payments.domain.service.ReversalCutoff
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.PaymentProviderException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.support.PassThroughTx
import org.stuvvion.management.support.RecordingAudit

class PaymentRefundAndReconciliationTest {
    private val now = Instant.parse("2026-11-16T12:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val admin = Actor("admin-1", ActorType.PLATFORM_USER)

    private class PayRepo(vararg initial: Payment) : PaymentRepository {
        val rows = initial.associateBy { it.id }.toMutableMap()
        override suspend fun insert(payment: Payment) = payment.also { rows[it.id] = it }
        override suspend fun findById(id: UUID) = rows[id]
        override suspend fun hasRefundable(purpose: org.stuvvion.management.payments.api.model.PaymentPurpose, referenceId: java.util.UUID, since: java.time.Instant) = false
        override suspend fun findOpen(purpose: PaymentPurpose, referenceId: UUID): Payment? = null
        override suspend fun update(payment: Payment, expectedVersion: Long) = payment.copy(version = expectedVersion + 1).also { rows[it.id] = it }
        override suspend fun markNotified(id: UUID, now: Instant) = true
        override suspend fun markReceiptSent(id: UUID, now: Instant) = true
        override suspend fun listReceiptPending(settledBefore: Instant, limit: Int) = emptyList<Payment>()
        override suspend fun listUnnotified(finalBefore: Instant, limit: Int) = emptyList<Payment>()
        override suspend fun listStalePending(createdBefore: Instant, limit: Int) = rows.values.filter { it.isOpen && it.createdAt < createdBefore }
        override suspend fun list(query: ListPaymentsQuery) = rows.values.toList()
    }

    private class RefRepo : RefundRepository {
        val rows = mutableMapOf<UUID, Refund>()
        override suspend fun insertChecked(refund: Refund, paymentAmountMinor: Long): Refund {
            if (committedTotal(refund.paymentId) + refund.amountMinor > paymentAmountMinor) throw ConflictException("exceeds")
            if (rows.values.any { it.paymentId == refund.paymentId && it.requestKey == refund.requestKey }) throw ConflictException("key")
            rows[refund.id] = refund; return refund
        }
        override suspend fun findById(id: UUID) = rows[id]
        override suspend fun findByKey(paymentId: UUID, requestKey: String) = rows.values.firstOrNull { it.paymentId == paymentId && it.requestKey == requestKey }
        override suspend fun listForPayment(paymentId: UUID) = rows.values.filter { it.paymentId == paymentId }
        override suspend fun committedTotal(paymentId: UUID) = rows.values.filter { it.paymentId == paymentId && it.status != RefundStatus.FAILED }.sumOf { it.amountMinor }
        override suspend fun refundedTotals(paymentIds: Collection<UUID>): Map<UUID, Long> =
            rows.values.filter { it.paymentId in paymentIds && it.status == RefundStatus.SUCCEEDED }.groupBy { it.paymentId }.mapValues { (_, v) -> v.sumOf { it.amountMinor } }
        override suspend fun update(refund: Refund, expectedVersion: Long) = refund.copy(version = expectedVersion + 1).also { rows[it.id] = it }
        override suspend fun listPendingAtProvider(before: Instant, limit: Int) = rows.values.filter { it.status == RefundStatus.PENDING && it.providerRefundId != null }
    }

    private class Approvals : ApprovalApi {
        val consumed = mutableListOf<Triple<UUID, String, String>>(); var reject = false
        override suspend fun consume(approvalId: UUID, action: String, targetType: String, targetId: String, requestedBy: String) {
            if (reject) throw ConflictException("approval"); consumed += Triple(approvalId, action, targetId)
        }
    }

    private class FakeRefundGateway(var result: () -> ProviderRefundResult) : RefundGateway {
        override val provider = PaymentProvider.STRIPE
        var calls = 0
        override fun supports(payment: Payment) = payment.providerReference?.startsWith("pi_") == true
        override suspend fun refund(payment: Payment, refund: Refund): ProviderRefundResult { calls++; return result() }
        override suspend fun fetchRefund(providerRefundId: String) = result()
    }

    private fun paid(provider: PaymentProvider = PaymentProvider.STRIPE, ref: String? = "pi_1") =
        Payment.open(UUID.randomUUID(), provider, PaymentPurpose.INVOICE, UUID.randomUUID(), UUID.randomUUID(), 1000, "USD", "Invoice", now.minusSeconds(3600))
            .copy(status = PaymentStatus.SUCCEEDED, providerReference = ref, providerSessionId = "cs_1")

    private val approvals = Approvals(); private val audit = RecordingAudit(); private val refs = RefRepo()
    private fun service(p: Payment, gw: FakeRefundGateway?) =
        PaymentRefundService(PayRepo(p), refs, listOfNotNull(gw), approvals, audit, PassThroughTx, clock)
    private fun cmd(p: Payment, amount: Long? = null, key: String = "key-12345678", approval: UUID? = UUID.randomUUID()) = RefundPaymentCommand(p.id, amount, "cliente pidió devolución", key, approval)

    @Test fun `refund succeeds, consumes the approval for this exact payment and is audited`() = runTest {
        val p = paid(); val gw = FakeRefundGateway { ProviderRefundResult(RefundOutcome.SUCCEEDED, "re_1", null) }
        val r = service(p, gw).refund(cmd(p, 400), admin, null)
        assertEquals(RefundStatus.SUCCEEDED, r.status); assertEquals(400L, r.amountMinor); assertEquals("re_1", r.providerRefundId)
        assertEquals(Triple(approvals.consumed.single().first, "payment.refund", p.id.toString()), approvals.consumed.single())
        assertTrue(audit.records.any { it.action == "payment.refund.requested" } && audit.records.any { it.action == "payment.refund.succeeded" })
    }

    @Test fun `after the daily cutoff the API is not called and the bank has to refund`() = runTest {
        val p = paid().copy(settledAt = now.minusSeconds(86_400 + 3_600))
        val gw = FakeRefundGateway { ProviderRefundResult(RefundOutcome.FAILED, "pi_1", "refund_not_applied") }
        val s = PaymentRefundService(PayRepo(p), refs, listOf(gw), approvals, audit, PassThroughTx, clock, cutoffs = mapOf(PaymentProvider.STRIPE to ReversalCutoff.parse("17:00,17:50")))
        assertEquals(RefundStatus.MANUAL_REQUIRED, s.refund(cmd(p), admin, null).status); assertEquals(0, gw.calls)
        gw.result = { ProviderRefundResult(RefundOutcome.SUCCEEDED, "pi_1", null) } // un intento anterior sí se había aplicado
        refs.rows.clear()
        assertEquals(RefundStatus.SUCCEEDED, s.refund(cmd(p, key = "key-bbbbbbbb"), admin, null).status); assertEquals(0, gw.calls)
    }

    @Test fun `same requestKey never duplicates the refund nor the provider call nor the approval`() = runTest {
        val p = paid(); val gw = FakeRefundGateway { ProviderRefundResult(RefundOutcome.SUCCEEDED, "re_1", null) }; val s = service(p, gw)
        val a = s.refund(cmd(p, 400), admin, null); val b = s.refund(cmd(p, 400, approval = null), admin, null)
        assertEquals(a.id, b.id); assertEquals(1, gw.calls); assertEquals(1, approvals.consumed.size)
        try { s.refund(cmd(p, 999), admin, null); throw AssertionError("expected conflict") } catch (_: ConflictException) { }
    }

    @Test fun `cannot refund more than what was paid, counting refunds in progress`() = runTest {
        val p = paid(); val gw = FakeRefundGateway { ProviderRefundResult(RefundOutcome.PENDING, "re_1", null) }; val s = service(p, gw)
        s.refund(cmd(p, 700, "key-aaaaaaaa"), admin, null)
        try { s.refund(cmd(p, 400, "key-bbbbbbbb"), admin, null); throw AssertionError("expected conflict") } catch (_: ConflictException) { }
        assertEquals(300L, s.refund(cmd(p, null, "key-cccccccc"), admin, null).amountMinor) // por defecto, lo que queda
    }

    @Test fun `approval is mandatory and a rejected approval blocks the refund`() = runTest {
        val p = paid(); val s = service(p, FakeRefundGateway { ProviderRefundResult(RefundOutcome.SUCCEEDED, "re_1", null) })
        try { s.refund(cmd(p, approval = null), admin, null); throw AssertionError("expected invalid") } catch (_: InvalidInputException) { }
        approvals.reject = true
        try { s.refund(cmd(p), admin, null); throw AssertionError("expected conflict") } catch (_: ConflictException) { }
        assertTrue(refs.rows.isEmpty())
    }

    @Test fun `only succeeded payments can be refunded and reason is required`() = runTest {
        val open = paid().copy(status = PaymentStatus.PENDING); val s = service(open, null)
        try { s.refund(cmd(open), admin, null); throw AssertionError("expected conflict") } catch (_: ConflictException) { }
        val p = paid()
        try { service(p, null).refund(cmd(p).copy(reason = "x"), admin, null); throw AssertionError("expected invalid") } catch (_: InvalidInputException) { }
    }

    @Test fun `provider without automation goes to manual and needs a second person to confirm`() = runTest {
        val p = paid(PaymentProvider.NUVEI, "T-1"); val s = service(p, null)
        val r = s.refund(cmd(p), admin, null); assertEquals(RefundStatus.MANUAL_REQUIRED, r.status)
        try { s.confirm(r.id, "NUVEI-REF-9", admin, null); throw AssertionError("expected conflict") } catch (_: ConflictException) { }
        val done = s.confirm(r.id, "NUVEI-REF-9", Actor("admin-2", ActorType.PLATFORM_USER), null)
        assertEquals(RefundStatus.SUCCEEDED, done.status); assertEquals("NUVEI-REF-9", done.providerRefundId)
    }

    @Test fun `stripe payment without payment_intent reference falls back to manual`() = runTest {
        val p = paid(ref = "cs_only"); val gw = FakeRefundGateway { error("must not be called") }
        assertEquals(RefundStatus.MANUAL_REQUIRED, service(p, gw).refund(cmd(p), admin, null).status); assertEquals(0, gw.calls)
    }

    @Test fun `unknown provider outcome leaves the refund pending and the same key retries safely`() = runTest {
        val p = paid(); var fail = true
        val gw = FakeRefundGateway { if (fail) throw PaymentProviderException("down") else ProviderRefundResult(RefundOutcome.SUCCEEDED, "re_7", null) }
        val s = service(p, gw)
        try { s.refund(cmd(p), admin, null); throw AssertionError("expected provider error") } catch (_: PaymentProviderException) { }
        assertEquals(RefundStatus.PENDING, refs.rows.values.single().status)
        fail = false
        val r = s.refund(cmd(p, approval = null), admin, null)
        assertEquals(RefundStatus.SUCCEEDED, r.status); assertEquals(1, refs.rows.size); assertEquals(1, approvals.consumed.size)
    }

    @Test fun `refund is refused after the 48 hour window and allowed inside it`() = runTest {
        val gw = FakeRefundGateway { ProviderRefundResult(RefundOutcome.SUCCEEDED, "re_1", null) }
        val late = paid().copy(settledAt = now.minusSeconds(49 * 3600))
        try { service(late, gw).refund(cmd(late), admin, null); throw AssertionError("expected conflict") } catch (_: ConflictException) { }
        assertEquals(0, gw.calls); assertEquals(0, approvals.consumed.size) // no se gasta la aprobación
        val inside = paid().copy(settledAt = now.minusSeconds(47 * 3600))
        assertEquals(RefundStatus.SUCCEEDED, service(inside, gw).refund(cmd(inside), admin, null).status)
    }

    @Test fun `a definitive provider rejection frees the amount for a new refund`() = runTest {
        val p = paid(); var ok = false
        val gw = FakeRefundGateway { if (ok) ProviderRefundResult(RefundOutcome.SUCCEEDED, "re_2", null) else ProviderRefundResult(RefundOutcome.FAILED, null, "charge_already_refunded") }
        val s = service(p, gw)
        assertEquals(RefundStatus.FAILED, s.refund(cmd(p, key = "key-aaaaaaaa"), admin, null).status)
        ok = true
        assertEquals(1000L, s.refund(cmd(p, key = "key-bbbbbbbb"), admin, null).amountMinor)
    }

    @Test fun `a reversal done at the provider is recorded once and only after the provider confirms it`() = runTest {
        val p = paid(); var confirmed = false
        val gw = FakeRefundGateway { ProviderRefundResult(if (confirmed) RefundOutcome.SUCCEEDED else RefundOutcome.PENDING, "pi_1", null) }
        val s = service(p, gw)
        assertEquals(false, s.register(p.id, "pi_1", admin)) // el proveedor no lo confirma
        confirmed = true
        assertEquals(false, s.register(p.id, "pi_otra", admin)) // otra transacción (cobro duplicado)
        assertTrue(refs.rows.isEmpty())
        assertEquals(true, s.register(p.id, "pi_1", admin)); assertEquals(true, s.register(p.id, "pi_1", admin))
        assertEquals(RefundStatus.SUCCEEDED to 1000L, refs.rows.values.single().let { it.status to it.amountMinor })
        assertEquals(0, gw.calls) // nunca se pide otro reembolso
    }

    @Test fun `a reversal closes the refund that was waiting instead of creating another`() = runTest {
        val p = paid(); var outcome = RefundOutcome.PENDING
        val s = service(p, FakeRefundGateway { ProviderRefundResult(outcome, "re_1", null) })
        s.refund(cmd(p), admin, null)
        outcome = RefundOutcome.SUCCEEDED
        assertEquals(true, s.register(p.id, "pi_1", admin))
        assertEquals(RefundStatus.SUCCEEDED, refs.rows.values.single().status)
    }

    // ---- conciliación ----
    private class Applier : ApplyProviderEvent {
        val events = mutableListOf<ProviderEvent>()
        override suspend fun apply(provider: PaymentProvider, event: ProviderEvent): WebhookResult { events += event; return WebhookResult.PROCESSED }
    }
    private class StatusGw(val status: ProviderPaymentStatus?) : PaymentStatusGateway {
        override val provider = PaymentProvider.STRIPE
        override suspend fun fetchStatus(payment: Payment) = status ?: throw PaymentProviderException("down")
    }

    private fun pending(provider: PaymentProvider) = paid(provider).copy(status = PaymentStatus.PENDING, providerReference = null)

    private fun reconciler(rows: PayRepo, gw: PaymentStatusGateway?, applier: Applier, refund: PaymentRefundService) =
        PaymentReconciliationService(rows, refs, listOfNotNull(gw), emptyList(), applier, refund, Duration.ofMinutes(15), clock)

    @Test fun `reconciliation recovers a lost success, an expiry, and flags providers it cannot query`() = runTest {
        val a = pending(PaymentProvider.STRIPE); val b = pending(PaymentProvider.STRIPE); val c = pending(PaymentProvider.NUVEI); val d = pending(PaymentProvider.STRIPE)
        val rows = PayRepo(a, b, c, d); val applier = Applier(); val refundService = service(a, null)
        // un solo gateway fake no puede devolver distinto por cobro: se ejecuta por estado
        var r = reconciler(rows, StatusGw(ProviderPaymentStatus.Paid("pi_9", 1000, "USD")), applier, refundService).reconcile()
        assertEquals(3, r.checked); assertEquals(3, r.settled); assertEquals(1, r.unsupported)
        assertTrue(applier.events.all { it.outcome == WebhookOutcome.SUCCEEDED && it.amountMinor == 1000L && it.providerReference == "pi_9" })
        applier.events.clear()
        r = reconciler(rows, StatusGw(ProviderPaymentStatus.Expired), applier, refundService).reconcile()
        assertEquals(3, r.expired); assertTrue(applier.events.all { it.outcome == WebhookOutcome.EXPIRED })
        applier.events.clear()
        r = reconciler(rows, StatusGw(ProviderPaymentStatus.Open), applier, refundService).reconcile(); assertEquals(0, r.settled + r.expired); assertTrue(applier.events.isEmpty())
        r = reconciler(rows, StatusGw(null), applier, refundService).reconcile(); assertEquals(0, r.settled) // proveedor caído: se reintenta luego
    }

    @Test fun `recent pending payments are not reconciled yet`() = runTest {
        val fresh = pending(PaymentProvider.STRIPE).copy(createdAt = now.minusSeconds(60)); val applier = Applier()
        val r = reconciler(PayRepo(fresh), StatusGw(ProviderPaymentStatus.Paid("pi_1", 1000, "USD")), applier, service(fresh, null)).reconcile()
        assertEquals(0, r.checked); assertTrue(applier.events.isEmpty())
    }
}
