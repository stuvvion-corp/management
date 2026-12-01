package org.stuvvion.management.entitlements.api

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.entitlements.api.model.BillableSubscription

interface BillableSubscriptionsApi {
    suspend fun billable(periodEnd: Instant, afterId: UUID?, limit: Int): List<BillableSubscription>
}