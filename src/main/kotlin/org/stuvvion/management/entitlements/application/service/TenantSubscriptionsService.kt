package org.stuvvion.management.entitlements.application.service

import java.time.Clock
import java.util.UUID
import org.stuvvion.management.entitlements.api.TenantSubscriptionsApi
import org.stuvvion.management.entitlements.api.model.TenantSubscriptionView
import org.stuvvion.management.entitlements.application.command.AssignSubscriptionCommand
import org.stuvvion.management.entitlements.application.port.input.AssignSubscription
import org.stuvvion.management.entitlements.application.port.output.SubscriptionRepository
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
            AssignSubscriptionCommand(planVersionId, if (free) 0 else trialDays.coerceIn(0, Subscription.MAX_TRIAL_DAYS)),
            Actor(actorId, ActorType.PLATFORM_USER),
            correlationId,
        )
        return saved.toView()
    }

    private fun Subscription.toView() = TenantSubscriptionView(
        subscriptionId = id, appKey = appKey, planVersionId = planVersionId,
        status = effectiveStatus(clock.instant()).name, periodEnd = periodEnd, trialEnd = trialEnd, cancelAtPeriodEnd = cancelAtPeriodEnd,
    )

    private companion object {
        const val MAX_LIST = 100
    }
}
