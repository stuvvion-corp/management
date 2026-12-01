package org.stuvvion.management.entitlements.adapter.output.persistence

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.entitlements.api.BillableSubscriptionsApi
import org.stuvvion.management.entitlements.api.model.BillableSubscription
import org.stuvvion.management.shared.adapter.output.persistence.bindNullable

class R2dbcBillableSubscriptions(private val db: DatabaseClient) : BillableSubscriptionsApi {

    override suspend fun billable(periodEnd: Instant, afterId: UUID?, limit: Int): List<BillableSubscription> =
        db.sql(SQL)
            .bind("end", periodEnd.atOffset(ZoneOffset.UTC))
            .bindNullable("after", afterId, UUID::class.java)
            .bind("limit", limit)
            .map { row, _ ->
                BillableSubscription(
                    row.get("id", UUID::class.java)!!,
                    row.get("organization_id", UUID::class.java)!!,
                    row.get("app_key", String::class.java)!!,
                    row.get("plan_version_id", UUID::class.java)!!,
                    row.get("created_at", OffsetDateTime::class.java)!!.toInstant(),
                )
            }
            .flow()
            .toList()

    private companion object {
        const val SQL = """
            SELECT id, organization_id, app_key, plan_version_id, created_at
            FROM entitlements.subscription
            WHERE status IN ('ACTIVE', 'PAST_DUE')
              AND created_at < :end
              AND (:after IS NULL OR id > :after)
            ORDER BY id
            LIMIT :limit
        """
    }
}