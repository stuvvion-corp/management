package org.stuvvion.management.plans.application.port.input

import java.util.UUID
import org.stuvvion.management.plans.application.query.ListPlansQuery
import org.stuvvion.management.plans.application.result.PlanPage
import org.stuvvion.management.plans.domain.model.PlanDetail
import org.stuvvion.management.plans.domain.model.PlanVersion

interface PlatformPlanQueries {
    suspend fun list(query: ListPlansQuery): PlanPage
    suspend fun detail(planId: UUID): PlanDetail
    suspend fun version(planId: UUID, versionId: UUID): PlanVersion
}