package org.stuvvion.management.entitlements

import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.stuvvion.management.entitlements.domain.model.PeriodUnit
import org.stuvvion.management.entitlements.domain.model.Subscription
import org.stuvvion.management.entitlements.domain.model.SubscriptionStatus
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException

class SubscriptionTest {
    private val now = Instant.parse("2026-01-01T00:00:00Z")
    private fun sub(trial: Int = 0, period: PeriodUnit? = PeriodUnit.MONTH) =
        Subscription.start(UUID.randomUUID(), UUID.randomUUID(), "cms", UUID.randomUUID(), period, trial, "admin", now)

    @Test
    fun `starts as TRIAL with trial days and as ACTIVE without them`() {
        assertEquals(SubscriptionStatus.TRIAL, sub(14).status)
        assertEquals(SubscriptionStatus.ACTIVE, sub(0).status)
    }

    @Test
    fun `without trial and awaiting payment it starts PENDING_PAYMENT, is not operable and activates on payment with a fresh period`() {
        val pending = Subscription.start(UUID.randomUUID(), UUID.randomUUID(), "cms", UUID.randomUUID(), PeriodUnit.MONTH, 0, "owner", now, awaitPayment = true)
        assertEquals(SubscriptionStatus.PENDING_PAYMENT, pending.status)
        assertEquals(false, pending.status.isOperable)
        assertThrows(ConflictException::class.java) { pending.suspended("no payment yet", "admin", now) }
        val paidAt = now.plusSeconds(3_600)
        val active = pending.activatedFromTrial("payments", paidAt, PeriodUnit.MONTH).subscription
        assertEquals(SubscriptionStatus.ACTIVE, active.status)
        assertEquals(paidAt, active.periodStart)
        assertEquals(PeriodUnit.MONTH.after(paidAt), active.periodEnd)
    }

    @Test
    fun `renews from the end of the period, applies the scheduled plan and catches up when it is late`() {
        val end = PeriodUnit.MONTH.after(now); val plan = UUID.randomUUID()
        val renewed = sub().planChangeScheduled(plan, "owner", now).subscription.renewed(PeriodUnit.MONTH, end.plusSeconds(60)).subscription
        assertEquals(end, renewed.periodStart); assertEquals(Instant.parse("2026-03-01T00:00:00Z"), renewed.periodEnd)
        assertEquals(plan, renewed.planVersionId); assertEquals(null, renewed.pendingPlanVersionId)
        assertEquals(Instant.parse("2026-07-01T00:00:00Z"), sub().renewed(PeriodUnit.MONTH, Instant.parse("2026-06-15T00:00:00Z")).subscription.periodEnd)
        assertThrows(ConflictException::class.java) { sub().suspended("unpaid", "admin", now).subscription.renewed(PeriodUnit.MONTH, end) }
    }

    @Test
    fun `a trial still wins over awaitPayment`() {
        assertEquals(SubscriptionStatus.TRIAL, Subscription.start(UUID.randomUUID(), UUID.randomUUID(), "cms", UUID.randomUUID(), PeriodUnit.MONTH, 7, "owner", now, awaitPayment = true).status)
    }

    @Test
    fun `rejects trial days out of range`() {
        assertThrows(InvalidInputException::class.java) { sub(91) }
    }

    @Test
    fun `suspends and reactivates`() {
        val s = sub().suspended("unpaid", "admin", now).subscription
        assertEquals(SubscriptionStatus.SUSPENDED, s.status)
        assertThrows(ConflictException::class.java) { s.changedNow(UUID.randomUUID(), "admin", now) }
        assertEquals(SubscriptionStatus.ACTIVE, s.reactivated("admin", now).subscription.status)
    }

    @Test
    fun `cannot reactivate a subscription that is not suspended`() {
        assertThrows(ConflictException::class.java) { sub().reactivated("admin", now) }
    }

    @Test
    fun `rejects a blank reason`() {
        assertThrows(InvalidInputException::class.java) { sub().suspended("  ", "admin", now) }
    }

    @Test
    fun `scheduled cancellation takes effect at period end`() {
        val s = sub().cancellationScheduled("admin", now).subscription
        val end = s.periodEnd!!
        assertEquals(SubscriptionStatus.ACTIVE, s.effectiveStatus(now))
        assertEquals(SubscriptionStatus.CANCELED, s.effectiveStatus(end))
        assertNull(s.periodEnded(PeriodUnit.MONTH, "job", now))
        assertEquals(SubscriptionStatus.CANCELED, s.periodEnded(PeriodUnit.MONTH, "job", end)!!.subscription.status)
    }

    @Test
    fun `scheduled plan change is applied when the period closes`() {
        val next = UUID.randomUUID()
        val s = sub().planChangeScheduled(next, "admin", now).subscription
        assertNotNull(s.pendingPlanVersionId)
        assertEquals(next, s.periodEnded(PeriodUnit.MONTH, "job", s.periodEnd!!)!!.subscription.planVersionId)
    }

    @Test
    fun `expired trial is reported as PAST_DUE`() {
        val s = sub(7)
        assertEquals(SubscriptionStatus.PAST_DUE, s.effectiveStatus(s.trialEnd!!))
    }

    @Test
    fun `changing to the same plan version fails`() {
        val s = sub()
        assertThrows(InvalidInputException::class.java) { s.changedNow(s.planVersionId, "admin", now) }
    }
}