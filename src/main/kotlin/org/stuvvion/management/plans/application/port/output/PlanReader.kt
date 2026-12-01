package org.stuvvion.management.plans.application.port.output

import java.util.UUID
import org.stuvvion.management.plans.application.query.ListPlansQuery
import org.stuvvion.management.plans.application.query.PlanCursor
import org.stuvvion.management.plans.domain.model.Plan
import org.stuvvion.management.plans.domain.model.PlanDetail
import org.stuvvion.management.plans.domain.model.PlanVersion
import org.stuvvion.management.plans.domain.model.PublishedPlanDetail
import org.stuvvion.management.plans.domain.model.PublishedPlanSummary

interface PlanReader {
    suspend fun listPlans(query: ListPlansQuery): List<Plan>

    suspend fun planDetail(planId: UUID): PlanDetail?

    suspend fun listVisible(organizationId: UUID, appKey: String, cursor: PlanCursor?, limit: Int): List<PublishedPlanSummary>

    suspend fun findVisible(organizationId: UUID, planId: UUID): PublishedPlanDetail?

    suspend fun findAssignable(planVersionId: UUID, organizationId: UUID): PlanVersion?

    suspend fun findVersionById(planVersionId: UUID): PlanVersion?

    suspend fun planOf(planId: UUID): Plan?
}