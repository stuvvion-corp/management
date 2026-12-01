package org.stuvvion.management.billing.application.port.output

import java.util.UUID
import org.stuvvion.management.billing.domain.model.Rate

interface RateRepository {
    suspend fun upsert(rate: Rate): Rate
    suspend fun forPlanVersion(planVersionId: UUID): Map<String, Rate>
}
