package org.stuvvion.management.entitlements.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.dao.DuplicateKeyException
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.entitlements.application.port.output.SubscriptionRepository
import org.stuvvion.management.entitlements.application.query.SubscriptionCursor
import org.stuvvion.management.entitlements.domain.model.Subscription
import org.stuvvion.management.entitlements.domain.model.SubscriptionEvent
import org.stuvvion.management.entitlements.domain.model.SubscriptionStatus
import org.stuvvion.management.shared.adapter.output.persistence.bindNullable
import org.stuvvion.management.shared.domain.exception.ConflictException

class R2dbcSubscriptionRepository(private val db: DatabaseClient) : SubscriptionRepository {

    override suspend fun findLive(organizationId: UUID, appKey: String): Subscription? =
        db.sql(FIND_LIVE)
            .bind("org", organizationId)
            .bind("app", appKey)
            .map { row, _ -> row.toSubscription() }
            .awaitOneOrNull()

    override suspend fun findById(organizationId: UUID, id: UUID): Subscription? =
        db.sql(FIND_BY_ID)
            .bind("org", organizationId)
            .bind("id", id)
            .map { row, _ -> row.toSubscription() }
            .awaitOneOrNull()

    override suspend fun insert(subscription: Subscription): Subscription {
        try {
            db.sql(INSERT)
                .bind("id", subscription.id)
                .bind("org", subscription.organizationId)
                .bind("app", subscription.appKey)
                .bind("planVersion", subscription.planVersionId)
                .bind("status", subscription.status.name)
                .bind("periodStart", subscription.periodStart.atOffset(ZoneOffset.UTC))
                .bindNullable("periodEnd", subscription.periodEnd?.atOffset(ZoneOffset.UTC), OffsetDateTime::class.java)
                .bindNullable("trialEnd", subscription.trialEnd?.atOffset(ZoneOffset.UTC), OffsetDateTime::class.java)
                .bind("cancelAtEnd", subscription.cancelAtPeriodEnd)
                .bindNullable("pending", subscription.pendingPlanVersionId, UUID::class.java)
                .bind("createdBy", subscription.createdBy)
                .bind("createdAt", subscription.createdAt.atOffset(ZoneOffset.UTC))
                .bind("updatedAt", subscription.updatedAt.atOffset(ZoneOffset.UTC))
                .fetch()
                .awaitRowsUpdated()
        } catch (e: DuplicateKeyException) {
            throw ConflictException("the organization already has a live subscription for that application")
        }
        return subscription
    }

    override suspend fun update(subscription: Subscription, expectedVersion: Long): Subscription? =
        db.sql(UPDATE)
            .bind("id", subscription.id)
            .bind("org", subscription.organizationId)
            .bind("expected", expectedVersion)
            .bind("planVersion", subscription.planVersionId)
            .bind("status", subscription.status.name)
            .bind("periodStart", subscription.periodStart.atOffset(ZoneOffset.UTC))
            .bindNullable("periodEnd", subscription.periodEnd?.atOffset(ZoneOffset.UTC), OffsetDateTime::class.java)
            .bindNullable("trialEnd", subscription.trialEnd?.atOffset(ZoneOffset.UTC), OffsetDateTime::class.java)
            .bind("cancelAtEnd", subscription.cancelAtPeriodEnd)
            .bindNullable("pending", subscription.pendingPlanVersionId, UUID::class.java)
            .bind("updatedAt", subscription.updatedAt.atOffset(ZoneOffset.UTC))
            .map { row, _ -> row.toSubscription() }
            .awaitOneOrNull()

    override suspend fun insertEvent(event: SubscriptionEvent) {
        db.sql(INSERT_EVENT)
            .bind("id", event.id)
            .bind("sub", event.subscriptionId)
            .bind("org", event.organizationId)
            .bind("app", event.appKey)
            .bind("at", event.occurredAt.atOffset(ZoneOffset.UTC))
            .bind("actor", event.actorId)
            .bind("type", event.type.name)
            .bindNullable("fromStatus", event.fromStatus?.name, String::class.java)
            .bind("toStatus", event.toStatus.name)
            .bindNullable("fromPlan", event.fromPlanVersionId, UUID::class.java)
            .bind("toPlan", event.toPlanVersionId)
            .bindNullable("reason", event.reason, String::class.java)
            .bindNullable("correlation", event.correlationId, String::class.java)
            .fetch()
            .awaitRowsUpdated()
    }

    override suspend fun list(organizationId: UUID, cursor: SubscriptionCursor?, limit: Int): List<Subscription> {
        val spec = if (cursor == null) {
            db.sql(LIST_FIRST).bind("org", organizationId)
        } else {
            db.sql(LIST_AFTER)
                .bind("org", organizationId)
                .bind("cAt", cursor.createdAt.atOffset(ZoneOffset.UTC))
                .bind("cId", cursor.id)
        }
        return spec.bind("limit", limit)
            .map { row, _ -> row.toSubscription() }
            .flow()
            .toList()
    }

    private fun Readable.toSubscription() = Subscription(
        id = get("id", UUID::class.java)!!,
        organizationId = get("organization_id", UUID::class.java)!!,
        appKey = get("app_key", String::class.java)!!,
        planVersionId = get("plan_version_id", UUID::class.java)!!,
        status = SubscriptionStatus.valueOf(get("status", String::class.java)!!),
        periodStart = get("period_start", OffsetDateTime::class.java)!!.toInstant(),
        periodEnd = get("period_end", OffsetDateTime::class.java)?.toInstant(),
        trialEnd = get("trial_end", OffsetDateTime::class.java)?.toInstant(),
        cancelAtPeriodEnd = get("cancel_at_period_end", Boolean::class.javaObjectType)!!,
        pendingPlanVersionId = get("pending_plan_version_id", UUID::class.java),
        createdBy = get("created_by", String::class.java)!!,
        createdAt = get("created_at", OffsetDateTime::class.java)!!.toInstant(),
        updatedAt = get("updated_at", OffsetDateTime::class.java)!!.toInstant(),
        version = get("version", Long::class.javaObjectType)!!,
    )

    private companion object {
        const val COLUMNS = """
            id, organization_id, app_key, plan_version_id, status, period_start, period_end, trial_end,
            cancel_at_period_end, pending_plan_version_id, created_by, created_at, updated_at, version
        """

        const val FIND_LIVE = """
            SELECT $COLUMNS
            FROM entitlements.subscription
            WHERE organization_id = :org AND app_key = :app AND status <> 'CANCELED'
        """

        const val FIND_BY_ID = """
            SELECT $COLUMNS
            FROM entitlements.subscription
            WHERE organization_id = :org AND id = :id
        """

        const val INSERT = """
            INSERT INTO entitlements.subscription (
                id, organization_id, app_key, plan_version_id, status, period_start, period_end,
                trial_end, cancel_at_period_end, pending_plan_version_id, created_by, created_at,
                updated_at, version
            )
            VALUES (
                :id, :org, :app, :planVersion, :status, :periodStart, :periodEnd,
                :trialEnd, :cancelAtEnd, :pending, :createdBy, :createdAt, :updatedAt, 0
            )
        """

        const val UPDATE = """
            UPDATE entitlements.subscription
            SET plan_version_id = :planVersion,
                status = :status,
                period_start = :periodStart,
                period_end = :periodEnd,
                trial_end = :trialEnd,
                cancel_at_period_end = :cancelAtEnd,
                pending_plan_version_id = :pending,
                updated_at = :updatedAt,
                version = version + 1
            WHERE id = :id AND organization_id = :org AND version = :expected
            RETURNING $COLUMNS
        """

        const val INSERT_EVENT = """
            INSERT INTO entitlements.subscription_event (
                id, subscription_id, organization_id, app_key, occurred_at, actor_id,
                event_type, from_status, to_status, from_plan_version_id, to_plan_version_id,
                reason, correlation_id
            )
            VALUES (
                :id, :sub, :org, :app, :at, :actor, :type, :fromStatus, :toStatus,
                :fromPlan, :toPlan, :reason, :correlation
            )
        """

        const val LIST_FIRST = """
            SELECT $COLUMNS
            FROM entitlements.subscription
            WHERE organization_id = :org
            ORDER BY created_at DESC, id DESC
            LIMIT :limit
        """

        const val LIST_AFTER = """
            SELECT $COLUMNS
            FROM entitlements.subscription
            WHERE organization_id = :org
              AND (created_at, id) < (:cAt, :cId)
            ORDER BY created_at DESC, id DESC
            LIMIT :limit
        """
    }
}