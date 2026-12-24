package org.stuvvion.management.entitlements.application.service

import java.time.Clock
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.catalog.api.ApplicationLookup
import org.stuvvion.management.entitlements.application.command.AssignSubscriptionCommand
import org.stuvvion.management.entitlements.application.command.ChangePlanCommand
import org.stuvvion.management.entitlements.application.command.ChangeTiming
import org.stuvvion.management.entitlements.application.port.input.AssignSubscription
import org.stuvvion.management.entitlements.application.port.input.ChangeSubscriptionPlan
import org.stuvvion.management.entitlements.application.port.input.GetEffectiveEntitlements
import org.stuvvion.management.entitlements.application.port.input.ListSubscriptions
import org.stuvvion.management.entitlements.application.port.input.ReactivateSubscription
import org.stuvvion.management.entitlements.application.port.input.ScheduleCancellation
import org.stuvvion.management.entitlements.application.port.input.SuspendSubscription
import org.stuvvion.management.entitlements.application.port.output.EffectiveEntitlementsReader
import org.stuvvion.management.entitlements.application.port.output.SubscriptionRepository
import org.stuvvion.management.entitlements.application.query.SubscriptionCursor
import org.stuvvion.management.entitlements.application.result.SubscriptionPage
import org.stuvvion.management.entitlements.domain.model.ApplicationKey
import org.stuvvion.management.entitlements.domain.model.Caller
import org.stuvvion.management.entitlements.domain.model.EffectiveEntitlements
import org.stuvvion.management.entitlements.domain.model.PeriodUnit
import org.stuvvion.management.entitlements.domain.model.SubscriptionStatus
import org.stuvvion.management.entitlements.domain.model.Subscription
import org.stuvvion.management.entitlements.domain.model.SubscriptionEvent
import org.stuvvion.management.entitlements.domain.model.SubscriptionEventType
import org.stuvvion.management.entitlements.domain.model.Transition
import org.stuvvion.management.organizations.api.OrganizationLookup
import org.stuvvion.management.plans.api.PlanCatalogApi
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.util.Uuid7

class EntitlementService(
    private val subscriptions: SubscriptionRepository,
    private val reader: EffectiveEntitlementsReader,
    private val plans: PlanCatalogApi,
    private val organizations: OrganizationLookup,
    private val applications: ApplicationLookup,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
) : AssignSubscription, ChangeSubscriptionPlan, ScheduleCancellation, SuspendSubscription,
    ReactivateSubscription, ListSubscriptions, GetEffectiveEntitlements {

    override suspend fun assign(
        organizationId: UUID,
        command: AssignSubscriptionCommand,
        actor: Actor,
        correlationId: String?,
    ): Subscription {
        val now = now()
        if (!organizations.isActive(organizationId)) throw NotFoundException("organization")

        val plan = plans.findAssignable(command.planVersionId, organizationId) ?: throw NotFoundException("plan version")
        if (!applications.isActive(plan.appKey)) throw NotFoundException("application")

        val subscription = Subscription.start(
            Uuid7.next(now), organizationId, plan.appKey, plan.planVersionId,
            PeriodUnit.fromName(plan.period), command.trialDays, actor.id, now, command.awaitPayment,
        )
        val saved = tx.inTransaction {
            if (subscriptions.findLive(organizationId, plan.appKey) != null) {
                throw ConflictException("the organization already has a live subscription for that application")
            }
            val inserted = subscriptions.insert(subscription)
            val transition = Transition(inserted, SubscriptionEventType.ASSIGNED)
            subscriptions.insertEvent(SubscriptionEvent.of(Uuid7.next(now), null, transition, actor.id, correlationId, now))
            audit.record(auditRecord(actor, transition.type, inserted, correlationId, mapOf("planVersionId" to inserted.planVersionId.toString())))
            inserted
        }
        reader.evict(organizationId, saved.appKey)
        return saved
    }

    override suspend fun change(
        organizationId: UUID,
        subscriptionId: UUID,
        command: ChangePlanCommand,
        actor: Actor,
        correlationId: String?,
    ): Subscription {
        val now = now()
        val target = plans.findAssignable(command.planVersionId, organizationId) ?: throw NotFoundException("plan version")
        return mutate(organizationId, subscriptionId, command.expectedVersion, actor, correlationId, now) { current ->
            if (target.appKey != current.appKey) throw InvalidInputException("the plan belongs to a different application")
            when (command.timing) {
                ChangeTiming.NOW -> current.changedNow(target.planVersionId, actor.id, now)
                ChangeTiming.PERIOD_END -> current.planChangeScheduled(target.planVersionId, actor.id, now)
            }
        }
    }

    override suspend fun scheduleCancellation(
        organizationId: UUID,
        subscriptionId: UUID,
        expectedVersion: Long,
        actor: Actor,
        correlationId: String?,
    ): Subscription {
        val now = now()
        return mutate(organizationId, subscriptionId, expectedVersion, actor, correlationId, now) { it.cancellationScheduled(actor.id, now) }
    }

    override suspend fun suspendSubscription(
        organizationId: UUID,
        subscriptionId: UUID,
        reason: String,
        expectedVersion: Long,
        actor: Actor,
        correlationId: String?,
    ): Subscription {
        val now = now()
        return mutate(organizationId, subscriptionId, expectedVersion, actor, correlationId, now) { it.suspended(reason, actor.id, now) }
    }

    override suspend fun reactivate(
        organizationId: UUID,
        subscriptionId: UUID,
        expectedVersion: Long,
        actor: Actor,
        correlationId: String?,
    ): Subscription {
        val now = now()
        return mutate(organizationId, subscriptionId, expectedVersion, actor, correlationId, now) { it.reactivated(actor.id, now) }
    }

    override suspend fun renew(
        organizationId: UUID,
        subscriptionId: UUID,
        unit: PeriodUnit,
        expectedVersion: Long,
        actor: Actor,
        correlationId: String?,
    ): Subscription {
        val now = now()
        return mutate(organizationId, subscriptionId, expectedVersion, actor, correlationId, now) { it.renewed(unit, now) }
    }

    override suspend fun activate(
        organizationId: UUID,
        subscriptionId: UUID,
        expectedVersion: Long,
        actor: Actor,
        correlationId: String?,
    ): Subscription {
        val now = now()
        // Si espera el primer pago, el período se reinicia con la duración del plan.
        val current = subscriptions.findById(organizationId, subscriptionId)
        val unit = if (current?.status == SubscriptionStatus.PENDING_PAYMENT) plans.findAssignable(current.planVersionId, organizationId)?.let { PeriodUnit.fromName(it.period) } else null
        return mutate(organizationId, subscriptionId, expectedVersion, actor, correlationId, now) { it.activatedFromTrial(actor.id, now, unit) }
    }

    override suspend fun list(organizationId: UUID, cursor: SubscriptionCursor?, limit: Int): SubscriptionPage {
        if (!organizations.exists(organizationId)) throw NotFoundException("organization")
        val size = limit.coerceIn(1, MAX_PAGE)
        val rows = subscriptions.list(organizationId, cursor, size + 1)
        val items = rows.take(size)
        return SubscriptionPage(items, if (rows.size > size) items.last().let { SubscriptionCursor(it.createdAt, it.id) } else null)
    }

    override suspend fun get(caller: Caller, organizationId: UUID, appKey: String?): EffectiveEntitlements {
        val app = when (caller) {
            is Caller.Platform -> appKey ?: throw InvalidInputException("app is required")
            is Caller.Tenant -> {
                if (caller.organizationId != organizationId) throw NotFoundException("entitlements")
                appKey ?: throw InvalidInputException("app is required")
            }
            is Caller.Service -> {
                if (appKey != null && appKey != caller.appKey) throw NotFoundException("entitlements")
                caller.appKey
            }
        }
        return reader.find(organizationId, ApplicationKey.require(app)) ?: throw NotFoundException("entitlements")
    }

    private suspend fun mutate(
        organizationId: UUID,
        subscriptionId: UUID,
        expectedVersion: Long,
        actor: Actor,
        correlationId: String?,
        now: java.time.Instant,
        transition: (Subscription) -> Transition,
    ): Subscription {
        var appKey: String? = null
        val saved = tx.inTransaction {
            val current = subscriptions.findById(organizationId, subscriptionId) ?: throw NotFoundException("subscription")
            if (current.version != expectedVersion) throw ConflictException("subscription was modified by someone else")
            appKey = current.appKey
            val result = transition(current)
            val updated = subscriptions.update(result.subscription, expectedVersion)
                ?: throw ConflictException("subscription was modified by someone else")
            val persisted = result.copy(subscription = updated)
            subscriptions.insertEvent(SubscriptionEvent.of(Uuid7.next(now), current, persisted, actor.id, correlationId, now))
            audit.record(
                auditRecord(
                    actor, persisted.type, updated, correlationId,
                    mapOf("from" to current.status.name, "to" to updated.status.name),
                ),
            )
            updated
        }
        reader.evict(organizationId, appKey ?: saved.appKey)
        return saved
    }

    private fun auditRecord(
        actor: Actor,
        type: SubscriptionEventType,
        subscription: Subscription,
        correlationId: String?,
        metadata: Map<String, String>,
    ) = AuditRecord(
        actor = actor,
        action = "subscription.${type.name.lowercase()}",
        targetType = "subscription",
        targetId = subscription.id.toString(),
        organizationId = subscription.organizationId,
        outcome = AuditOutcome.SUCCESS,
        correlationId = correlationId,
        metadata = metadata + ("appKey" to subscription.appKey),
    )

    private fun now() = clock.instant().truncatedTo(ChronoUnit.MICROS)

    private companion object {
        const val MAX_PAGE = 100
    }
}
