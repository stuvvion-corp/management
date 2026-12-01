package org.stuvvion.management.plans.application.port.input

import java.util.UUID
import org.stuvvion.management.plans.application.query.PlanCursor
import org.stuvvion.management.plans.application.result.PublishedPlanPage
import org.stuvvion.management.plans.domain.model.PublishedPlanDetail

interface TenantPlanQueries {
    suspend fun list(organizationId: UUID, appKey: String, cursor: PlanCursor?, limit: Int): PublishedPlanPage
    suspend fun get(organizationId: UUID, planId: UUID): PublishedPlanDetail
}