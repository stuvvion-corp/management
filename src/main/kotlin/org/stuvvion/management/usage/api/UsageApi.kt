package org.stuvvion.management.usage.api

import java.util.UUID
import org.stuvvion.management.usage.domain.model.UsageTotal

interface UsageApi {
    suspend fun totals(organizationId: UUID, appKey: String, period: String): List<UsageTotal>

    suspend fun closePeriod(organizationId: UUID, appKey: String, period: String, closedBy: String)
}