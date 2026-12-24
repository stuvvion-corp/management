package org.stuvvion.management.billing

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.stuvvion.management.billing.application.command.EnrollAutoRenewalCommand
import org.stuvvion.management.billing.application.port.input.ManageInvoices
import org.stuvvion.management.billing.application.port.output.AutoRenewalRepository
import org.stuvvion.management.billing.application.port.output.CardTokenVault
import org.stuvvion.management.billing.application.port.output.RenewalMailer
import org.stuvvion.management.billing.application.service.AutoRenewalActivation
import org.stuvvion.management.billing.application.service.AutoRenewalService
import org.stuvvion.management.billing.application.service.InvoicePaymentSettlement
import org.stuvvion.management.billing.application.service.PayableInvoices
import org.stuvvion.management.billing.application.service.RecurringInvoices
import org.stuvvion.management.billing.application.service.TaxInvoicing
import org.stuvvion.management.billing.domain.model.AutoRenewal
import org.stuvvion.management.billing.domain.model.AutoRenewalStatus
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.entitlements.api.TenantSubscriptionsApi
import org.stuvvion.management.entitlements.api.model.TenantSubscriptionView
import org.stuvvion.management.payments.api.PaymentsApi
import org.stuvvion.management.payments.api.model.CardPaymentRequest
import org.stuvvion.management.payments.api.model.CardPaymentResult
import org.stuvvion.management.payments.api.model.CheckoutRequest
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.api.model.PaymentSettlement
import org.stuvvion.management.payments.api.model.ThreeDsBrowser
import org.stuvvion.management.plans.api.PlanPricingApi
import org.stuvvion.management.plans.api.model.PlanPrice
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.PaymentNotSentException
import org.stuvvion.management.shared.domain.exception.PaymentProviderException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.support.FakeInvoices
import org.stuvvion.management.support.PassThroughTx
import org.stuvvion.management.support.RecordingAudit

/** Recurrencia: aceptación, primer cobro con 3DS y renovaciones que nunca cobran de más ni dos veces. */
class AutoRenewalTest {
    private var now = Instant.parse("2026-12-24T15:00:00Z")
    private val clock = object : Clock() {
        override fun instant() = now
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
    }
    private val org = UUID.randomUUID(); private val plan = UUID.randomUUID(); private val dearer = UUID.randomUUID()
    private val owner = Actor("tenant-user:1", ActorType.PLATFORM_USER)

    private val store = object : AutoRenewalRepository {
        var row: AutoRenewal? = null
        override suspend fun find(subscriptionId: UUID) = row?.takeIf { it.subscriptionId == subscriptionId }
        override suspend fun save(renewal: AutoRenewal): Boolean {
            if (row != null && row!!.version != renewal.version) return false
            row = renewal.copy(version = renewal.version + 1); return true
        }
        override suspend fun listDue(now: Instant, limit: Int) = listOfNotNull(row?.takeIf { it.status == AutoRenewalStatus.ACTIVE && !it.nextAttemptAt!!.isAfter(now) })
        override suspend fun listToNotify(from: Instant, until: Instant, limit: Int) =
            listOfNotNull(row?.takeIf { it.status == AutoRenewalStatus.ACTIVE && it.dueAt!!.isAfter(from) && !it.dueAt!!.isAfter(until) && it.noticeSentFor != it.dueAt })
    }
    private val subs = object : TenantSubscriptionsApi {
        var row: TenantSubscriptionView? = TenantSubscriptionView(UUID.randomUUID(), "cms", plan, "PENDING_PAYMENT", now.plus(Duration.ofDays(31)), null, false)
        override suspend fun listLive(organizationId: UUID) = listOfNotNull(row)
        override suspend fun findLive(organizationId: UUID, appKey: String) = row
        override suspend fun subscribe(organizationId: UUID, appKey: String, planVersionId: UUID, trialDays: Int, actorId: String, correlationId: String?) = row!!
        override suspend fun changePlan(organizationId: UUID, appKey: String, planVersionId: UUID, immediately: Boolean, actorId: String, correlationId: String?) = row!!
        override suspend fun confirmPayment(organizationId: UUID, appKey: String, actorId: String, correlationId: String?) {
            if (row?.status == "PENDING_PAYMENT") row = row!!.copy(status = "ACTIVE", periodEnd = now.month(1))
        }
        override suspend fun renewPeriod(organizationId: UUID, appKey: String, expectedPeriodEnd: Instant, actorId: String, correlationId: String?): TenantSubscriptionView {
            if (row!!.periodEnd == expectedPeriodEnd) row = row!!.copy(periodEnd = expectedPeriodEnd.month(1), planVersionId = row!!.pendingPlanVersionId ?: row!!.planVersionId, pendingPlanVersionId = null)
            return row!!
        }
    }
    private fun Instant.month(n: Long) = atZone(ZoneOffset.UTC).plusMonths(n).toInstant()
    private val pricing = object : PlanPricingApi {
        override suspend fun price(planVersionId: UUID) = PlanPrice(planVersionId, "USD", if (planVersionId == dearer) 9000 else 5000, "RECURRING", "MONTH", emptyMap())
    }
    private val invoices = FakeInvoices()
    private val manage = object : ManageInvoices {
        override suspend fun issue(id: UUID, expectedVersion: Long, actor: Actor, correlationId: String?): Invoice {
            invoices.updateStatus(id, expectedVersion, InvoiceStatus.ISSUED, null, now); return invoices.invoices[id]!!
        }
        override suspend fun pay(id: UUID, expectedVersion: Long, actor: Actor, correlationId: String?) = error("unused")
        override suspend fun void(id: UUID, expectedVersion: Long, reason: String, actor: Actor, correlationId: String?) = error("unused")
    }
    private val payments = object : PaymentsApi {
        val sent = mutableListOf<CardPaymentRequest>(); var reply: () -> String = { "SUCCEEDED" }; var unresolved = false
        override suspend fun hasRefundablePayment(purpose: PaymentPurpose, referenceId: UUID, refundableSince: Instant) = false
        override suspend fun startCheckout(request: CheckoutRequest) = error("unused")
        override suspend fun startEmbeddedCheckout(request: CheckoutRequest) = error("unused")
        override suspend fun hasUnresolvedCardPayment(purpose: PaymentPurpose, referenceId: UUID) = unresolved
        override suspend fun startCardPayment(request: CardPaymentRequest): CardPaymentResult {
            sent += request
            val status = reply()
            if (status == "SUCCEEDED") settle(request.referenceId, true)
            return CardPaymentResult(UUID.randomUUID(), "NUVEI", status, null)
        }
    }
    private val vault = object : CardTokenVault {
        override val keyId = "k1"
        override fun seal(token: String, subscriptionId: UUID) = "sealed:$token"
        override fun open(cipher: String, keyId: String, subscriptionId: UUID) = cipher.removePrefix("sealed:")
    }
    private val mails = mutableListOf<String>()
    private val mailer = object : RenewalMailer {
        override suspend fun upcoming(renewal: AutoRenewal) { mails += "upcoming" }
        override suspend fun notCharged(renewal: AutoRenewal) { mails += renewal.status.name + ":" + renewal.reason }
    }
    private val audit = RecordingAudit()
    private val activation = AutoRenewalActivation(store, subs, clock)
    private val settlement = InvoicePaymentSettlement(invoices, audit, PassThroughTx, clock, subs, TaxInvoicing.Disabled, activation)
    private val recurring = RecurringInvoices(invoices, manage, clock)
    private val service = AutoRenewalService(store, PayableInvoices(invoices, TaxInvoicing.Disabled), recurring, payments, subs, pricing, vault, mailer, activation, audit, clock, Duration.ofDays(3))
    private lateinit var first: Invoice

    @BeforeEach fun firstInvoice() = kotlinx.coroutines.runBlocking {
        first = recurring.forPeriod(org, "cms", subs.row!!.subscriptionId, pricing.price(plan), "2026-12", owner, null)
    }

    private suspend fun settle(invoiceId: UUID, byCard: Boolean) =
        settlement.onSettled(PaymentSettlement(UUID.randomUUID(), PaymentPurpose.INVOICE, invoiceId, org, true, "nuvei:RB", byCard))
    private suspend fun enroll(amount: Long = 5000, invoice: UUID = first.id) = service.enroll(EnrollAutoRenewalCommand(org, invoice, "tok", "vi", "1111", "12/2030", "a@b.com", amount, "MONTH",
        "2026-12", owner.id, ThreeDsBrowser("https://api/r", "1.1.1.1", "es", false, 24, 1, 1, 300, "UA", "*/*")), owner, null)
    private suspend inline fun <reified T : Throwable> failsWith(block: () -> Unit) {
        try { block() } catch (e: Throwable) { if (e is T) return; throw e }
        throw AssertionError("expected " + T::class.simpleName)
    }
    private suspend fun due() { now = store.row!!.nextAttemptAt!!.plusSeconds(60); service.chargeDue() }

    @Test fun `the first charge is authenticated, activates the renewal and leaves the consent on record`() = runTest {
        enroll()
        assertTrue(payments.sent.single().threeDs != null)
        assertEquals(AutoRenewalStatus.ACTIVE, store.row!!.status); assertEquals(Instant.parse("2027-01-24T15:00:00Z"), store.row!!.dueAt)
        assertEquals("sealed:tok", store.row!!.card.tokenCipher)
        val consent = audit.records.single { it.action == "billing.auto_renewal.accepted" }.metadata
        assertEquals("5000", consent["amountMinor"]); assertEquals("MONTH", consent["period"]); assertEquals("1.1.1.1", consent["ip"])
        assertTrue(audit.records.none { r -> r.metadata.values.any { "tok" == it } })
    }

    @Test fun `without an approved charge of that card nothing is activated`() = runTest {
        payments.reply = { "AUTHENTICATION_REQUIRED" }; enroll()
        settle(first.id, byCard = false) // la terminó pagando con el modal
        assertEquals(AutoRenewalStatus.PENDING, store.row!!.status); assertEquals("ACTIVE", subs.row!!.status)
    }

    @Test fun `the accepted price must be the current one`() = runTest {
        failsWith<ConflictException> { enroll(amount = 100) }
        payments.unresolved = true; failsWith<ConflictException> { enroll() }
        assertNull(store.row); assertTrue(payments.sent.isEmpty())
    }

    @Test fun `renews each month once, without 3DS, after a notice`() = runTest {
        enroll()
        assertEquals(0, service.sendNotices())
        now = Instant.parse("2027-01-22T15:00:00Z")
        assertEquals(1, service.sendNotices()); assertEquals(0, service.sendNotices()); assertEquals(0, service.chargeDue())
        due()
        assertEquals(2, payments.sent.size); assertNull(payments.sent.last().threeDs); assertEquals("tok", payments.sent.last().cardToken)
        assertEquals(Instant.parse("2027-02-24T15:00:00Z"), subs.row!!.periodEnd); assertEquals(subs.row!!.periodEnd, store.row!!.dueAt)
        assertEquals(listOf("2026-12", "2027-01"), invoices.invoices.values.map { it.period })
        assertEquals(0, service.chargeDue()); settle(payments.sent.last().referenceId, true) // aviso repetido
        assertEquals(Instant.parse("2027-02-24T15:00:00Z"), subs.row!!.periodEnd)
        due(); assertEquals(3, payments.sent.size)
    }

    @Test fun `a declined renewal is retried three times on the same invoice and then stops`() = runTest {
        enroll(); payments.reply = { "DECLINED" }
        repeat(4) { due() }
        assertEquals(AutoRenewalStatus.FAILED, store.row!!.status); assertEquals(5, payments.sent.size)
        assertEquals(1, payments.sent.drop(1).map { it.referenceId }.distinct().size)
        assertEquals(listOf("ACTIVE:declined", "ACTIVE:declined", "ACTIVE:declined", "FAILED:declined"), mails)
        // Con otra tarjeta paga la factura pendiente y la renovación vuelve a quedar activa.
        payments.reply = { "SUCCEEDED" }; enroll(invoice = payments.sent.last().referenceId)
        assertEquals(AutoRenewalStatus.ACTIVE, store.row!!.status); assertEquals(Instant.parse("2027-02-24T15:00:00Z"), store.row!!.dueAt)
    }

    @Test fun `an unknown result is never charged again and a late approval recovers it`() = runTest {
        enroll(); payments.reply = { throw PaymentProviderException("timeout") }
        due(); payments.unresolved = true; assertEquals(AutoRenewal.AWAITING, store.row!!.reason)
        repeat(8) { if (store.row!!.status == AutoRenewalStatus.ACTIVE) due() }
        assertEquals(2, payments.sent.size); assertEquals(AutoRenewal.UNRESOLVED, store.row!!.reason); assertEquals(AutoRenewalStatus.FAILED, store.row!!.status)
        settle(payments.sent.last().referenceId, true)
        assertEquals(AutoRenewalStatus.ACTIVE, store.row!!.status); assertEquals(Instant.parse("2027-02-24T15:00:00Z"), store.row!!.dueAt)
    }

    @Test fun `a request that never left is retried soon and does not count`() = runTest {
        enroll(); payments.reply = { throw PaymentNotSentException("down") }; due()
        assertEquals(0, store.row!!.attempts); assertEquals(now.plus(Duration.ofHours(1)), store.row!!.nextAttemptAt)
    }

    @Test fun `never charges more than what was accepted`() = runTest {
        enroll(); subs.row = subs.row!!.copy(pendingPlanVersionId = dearer); due()
        assertEquals(1, payments.sent.size); assertEquals(AutoRenewal.CONSENT_REQUIRED, store.row!!.reason); assertEquals(listOf("FAILED:consent_required"), mails)
    }

    @Test fun `cancelling deletes the card and stops the charges, also when the subscription ends`() = runTest {
        enroll(); service.cancel(org, "cms", owner, null)
        assertNull(store.row!!.card.tokenCipher); now = Instant.parse("2027-01-25T15:00:00Z"); assertEquals(0, service.chargeDue()); assertEquals(1, payments.sent.size)
        assertEquals("ACTIVE", subs.row!!.status)
    }

    @Test fun `a subscription that ends is not charged`() = runTest {
        enroll(); subs.row = subs.row!!.copy(cancelAtPeriodEnd = true); due()
        assertEquals(1, payments.sent.size); assertEquals(AutoRenewalStatus.CANCELLED, store.row!!.status)
    }
}
