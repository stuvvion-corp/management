package org.stuvvion.management.plans.api

import java.util.UUID
import org.stuvvion.management.plans.api.model.PlanPrice

interface PlanPricingApi {
    suspend fun price(planVersionId: UUID): PlanPrice?
}