package org.stuvvion.management.entitlements.domain.model

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException

data class Subscription(
    val id: UUID,
    val organizationId: UUID,
    val appKey: String,
    val planVersionId: UUID,
    val status: SubscriptionStatus,
    val periodStart: Instant,
    val periodEnd: Instant?,
    val trialEnd: Instant?,
    val cancelAtPeriodEnd: Boolean,
    val pendingPlanVersionId: UUID?,
    val createdBy: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    val version: Long,
) {
    fun effectiveStatus(now: Instant): SubscriptionStatus = when {
        status == SubscriptionStatus.CANCELED -> SubscriptionStatus.CANCELED
        cancelAtPeriodEnd && periodEnd != null && !now.isBefore(periodEnd) -> SubscriptionStatus.CANCELED
        status == SubscriptionStatus.TRIAL && trialEnd != null && !now.isBefore(trialEnd) -> SubscriptionStatus.PAST_DUE
        else -> status
    }

    fun changedNow(newPlanVersionId: UUID, by: String, now: Instant): Transition {
        requireOperable("change the plan")
        if (newPlanVersionId == planVersionId) throw InvalidInputException("the subscription already uses that plan version")
        return Transition(
            copy(planVersionId = newPlanVersionId, pendingPlanVersionId = null, updatedAt = now),
            SubscriptionEventType.PLAN_CHANGED,
        )
    }

    fun planChangeScheduled(newPlanVersionId: UUID, by: String, now: Instant): Transition {
        requireOperable("schedule a plan change")
        if (newPlanVersionId == planVersionId) throw InvalidInputException("the subscription already uses that plan version")
        if (periodEnd == null) throw ConflictException("a subscription without a period end cannot schedule a change; change it immediately")
        if (cancelAtPeriodEnd) throw ConflictException("a cancellation is already scheduled for the end of the period")
        return Transition(
            copy(pendingPlanVersionId = newPlanVersionId, updatedAt = now),
            SubscriptionEventType.PLAN_CHANGE_SCHEDULED,
        )
    }

    fun cancellationScheduled(by: String, now: Instant): Transition {
        requireOperable("cancel")
        if (cancelAtPeriodEnd) throw ConflictException("the cancellation is already scheduled")
        if (periodEnd == null) throw ConflictException("a subscription without a period end has no period to wait for")
        return Transition(
            copy(cancelAtPeriodEnd = true, pendingPlanVersionId = null, updatedAt = now),
            SubscriptionEventType.CANCEL_SCHEDULED,
        )
    }

    fun suspended(reason: String, by: String, now: Instant): Transition {
        requireOperable("suspend")
        return Transition(
            copy(status = SubscriptionStatus.SUSPENDED, updatedAt = now),
            SubscriptionEventType.SUSPENDED,
            normalizeReason(reason),
        )
    }

    fun reactivated(by: String, now: Instant): Transition {
        if (status != SubscriptionStatus.SUSPENDED) throw ConflictException("only a suspended subscription can be reactivated")
        return Transition(copy(status = SubscriptionStatus.ACTIVE, updatedAt = now), SubscriptionEventType.REACTIVATED)
    }

    /** Convierte una prueba (o una prueba vencida) en suscripción activa. Reutiliza el evento REACTIVATED (la restricción de BD no admite uno nuevo). */
    fun activatedFromTrial(by: String, now: Instant, unit: PeriodUnit? = null): Transition {
        if (status == SubscriptionStatus.PENDING_PAYMENT) {
            // Primer pago confirmado: el período empieza ahora (no cuando se creó la solicitud).
            return Transition(
                copy(status = SubscriptionStatus.ACTIVE, periodStart = now, periodEnd = unit?.after(now) ?: periodEnd, trialEnd = null, updatedAt = now),
                SubscriptionEventType.REACTIVATED,
            )
        }
        if (status != SubscriptionStatus.TRIAL && status != SubscriptionStatus.PAST_DUE) throw ConflictException("only a trial, past-due or payment-pending subscription can be activated")
        return Transition(copy(status = SubscriptionStatus.ACTIVE, trialEnd = null, updatedAt = now), SubscriptionEventType.REACTIVATED)
    }

    /**
     * Cuota del período siguiente pagada: empieza donde terminó el actual y aplica el cambio de plan programado. Si venía atrasada avanza hasta el
     * período vigente. [unit] es la del plan que queda.
     */
    fun renewed(unit: PeriodUnit, now: Instant): Transition {
        requireOperable("renew")
        var start = periodEnd ?: throw ConflictException("a subscription without a period end does not renew")
        var end = unit.after(start)
        while (!end.isAfter(now)) { start = end; end = unit.after(end) }
        return Transition(
            copy(planVersionId = pendingPlanVersionId ?: planVersionId, pendingPlanVersionId = null, periodStart = start, periodEnd = end, updatedAt = now),
            SubscriptionEventType.RENEWED,
        )
    }

    fun periodEnded(unit: PeriodUnit?, by: String, now: Instant): Transition? {
        val end = periodEnd ?: return null
        if (status == SubscriptionStatus.CANCELED || now.isBefore(end)) return null
        return when {
            cancelAtPeriodEnd -> Transition(
                copy(status = SubscriptionStatus.CANCELED, cancelAtPeriodEnd = false, pendingPlanVersionId = null, updatedAt = now),
                SubscriptionEventType.CANCELED,
            )
            pendingPlanVersionId != null -> Transition(
                copy(
                    planVersionId = pendingPlanVersionId, pendingPlanVersionId = null,
                    periodStart = end, periodEnd = unit?.after(end), updatedAt = now,
                ),
                SubscriptionEventType.PLAN_CHANGED,
            )
            else -> null
        }
    }

    private fun requireOperable(what: String) {
        if (!status.isOperable) throw ConflictException("cannot $what a subscription in status $status")
    }

    companion object {
        const val MAX_TRIAL_DAYS = 90

        fun start(
            id: UUID,
            organizationId: UUID,
            appKey: String,
            planVersionId: UUID,
            period: PeriodUnit?,
            trialDays: Int,
            by: String,
            now: Instant,
            awaitPayment: Boolean = false,
        ): Subscription {
            if (trialDays !in 0..MAX_TRIAL_DAYS) throw InvalidInputException("trialDays must be between 0 and $MAX_TRIAL_DAYS")
            return Subscription(
                id = id, organizationId = organizationId, appKey = ApplicationKey.require(appKey),
                planVersionId = planVersionId,
                status = when {
                    trialDays > 0 -> SubscriptionStatus.TRIAL
                    awaitPayment -> SubscriptionStatus.PENDING_PAYMENT
                    else -> SubscriptionStatus.ACTIVE
                },
                periodStart = now, periodEnd = period?.after(now),
                trialEnd = if (trialDays > 0) now.plusSeconds(trialDays * 86_400L) else null,
                cancelAtPeriodEnd = false, pendingPlanVersionId = null,
                createdBy = by, createdAt = now, updatedAt = now, version = 0,
            )
        }

        private fun normalizeReason(raw: String): String {
            val reason = raw.trim()
            if (reason.isEmpty() || reason.length > 500 || reason.any { it.isISOControl() }) {
                throw InvalidInputException("reason must be 1-500 characters without control characters")
            }
            return reason
        }
    }
}