package org.stuvvion.management.plans.api

import java.util.UUID
import org.stuvvion.management.plans.api.model.PlanVersionSnapshot

interface PlanCatalogApi {

    suspend fun findAssignable(planVersionId: UUID, organizationId: UUID): PlanVersionSnapshot?

    suspend fun snapshot(planVersionId: UUID): PlanVersionSnapshot?
}