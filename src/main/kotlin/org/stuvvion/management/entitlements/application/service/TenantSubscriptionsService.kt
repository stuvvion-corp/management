package org.stuvvion.management.entitlements.application.service

import java.time.Clock
import java.time.Instant
import java.util.UUID
import org.stuvvion.management.entitlements.api.TenantSubscriptionsApi
import org.stuvvion.management.entitlements.api.model.TenantSubscriptionView
import org.stuvvion.management.entitlements.application.command.AssignSubscriptionCommand
import org.stuvvion.management.entitlements.application.command.ChangePlanCommand
import org.stuvvion.management.entitlements.application.command.ChangeTiming
import org.stuvvion.management.entitlements.application.port.input.AssignSubscription
import org.stuvvion.management.entitlements.application.port.input.ChangeSubscriptionPlan
import org.stuvvion.management.entitlements.application.port.input.ReactivateSubscription
import org.stuvvion.management.entitlements.domain.model.SubscriptionStatus
import org.stuvvion.management.entitlements.application.port.output.SubscriptionRepository
import org.stuvvion.management.entitlements.domain.model.PeriodUnit
import org.stuvvion.management.entitlements.domain.model.Subscription
import org.stuvvion.management.plans.api.PlanCatalogApi
import org.stuvvion.management.plans.api.PlanPricingApi
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType

class TenantSubscriptionsService(
    private val subscriptions: SubscriptionRepository,
    private val assign: AssignSubscription,
    private val change: ChangeSubscriptionPlan,
    private val activator: ReactivateSubscription,
    private val plans: PlanCatalogApi,
    private val pricing: PlanPricingApi,
    private val clock: Clock,
) : TenantSubscriptionsApi {

    override suspend fun listLive(organizationId: UUID): List<TenantSubscriptionView> =
        subscriptions.list(organizationId, null, MAX_LIST).map { it.toView() }.filter { it.status != "CANCELED" }

    override suspend fun findLive(organizationId: UUID, appKey: String): TenantSubscriptionView? =
        subscriptions.findLive(organizationId, appKey)?.toView()?.takeIf { it.status != "CANCELED" }

    override suspend fun subscribe(
        organizationId: UUID, appKey: String, planVersionId: UUID, trialDays: Int, actorId: String, correlationId: String?,
    ): TenantSubscriptionView {
        val plan = plans.findAssignable(planVersionId, organizationId) ?: throw NotFoundException("plan version")
        if (plan.appKey != appKey) throw InvalidInputException("the plan belongs to a different application")
        val free = pricing.price(planVersionId)?.amountMinor == 0L
        val saved = assign.assign(
            organizationId,
            AssignSubscriptionCommand(planVersionId, if (free) 0 else trialDays.coerceIn(0, Subscription.MAX_TRIAL_DAYS), awaitPayment = !free && trialDays <= 0),
            Actor(actorId, ActorType.PLATFORM_USER),
            correlationId,
        )
        return saved.toView()
    }

    override suspend fun changePlan(
        organizationId: UUID, appKey: String, planVersionId: UUID, immediately: Boolean, actorId: String, correlationId: String?,
    ): TenantSubscriptionView {
        val plan = plans.findAssignable(planVersionId, organizationId) ?: throw NotFoundException("plan version")
        if (plan.appKey != appKey) throw InvalidInputException("the plan belongs to a different application")
        val current = subscriptions.findLive(organizationId, appKey) ?: throw NotFoundException("subscription")
        val saved = change.change(
            organizationId, current.id,
            ChangePlanCommand(planVersionId, if (immediately) ChangeTiming.NOW else ChangeTiming.PERIOD_END, current.version),
            Actor(actorId, ActorType.PLATFORM_USER), correlationId,
        )
        return saved.toView()
    }

    override suspend fun confirmPayment(organizationId: UUID, appKey: String, actorId: String, correlationId: String?) {
        val current = subscriptions.findLive(organizationId, appKey) ?: return
        if (current.status != SubscriptionStatus.PENDING_PAYMENT) return
        activator.activate(organizationId, current.id, current.version, Actor(actorId, ActorType.SYSTEM), correlationId)
    }

    override suspend fun renewPeriod(organizationId: UUID, appKey: String, expectedPeriodEnd: Instant, actorId: String, correlationId: String?): TenantSubscriptionView {
        val current = subscriptions.findLive(organizationId, appKey) ?: throw NotFoundException("subscription")
        val unit = PeriodUnit.fromName(pricing.price(current.pendingPlanVersionId ?: current.planVersionId)?.period)
        if (current.periodEnd != expectedPeriodEnd || current.status != SubscriptionStatus.ACTIVE || current.cancelAtPeriodEnd || unit == null) return current.toView()
        return activator.renew(organizationId, current.id, unit, current.version, Actor(actorId, ActorType.SYSTEM), correlationId).toView()
    }

    private fun Subscription.toView() = TenantSubscriptionView(
        subscriptionId = id, appKey = appKey, planVersionId = planVersionId,
        status = effectiveStatus(clock.instant()).name, periodEnd = periodEnd, trialEnd = trialEnd, cancelAtPeriodEnd = cancelAtPeriodEnd,
        pendingPlanVersionId = pendingPlanVersionId,
    )

    private companion object {
        const val MAX_LIST = 100
    }
}
