package org.stuvvion.management.plans.application.port.output

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.plans.domain.model.EntitlementDefinition
import org.stuvvion.management.plans.domain.model.Plan
import org.stuvvion.management.plans.domain.model.PlanVersion

interface PlanRepository {
    suspend fun insertPlan(plan: Plan): Plan

    suspend fun findPlan(id: UUID): Plan?

    suspend fun nextVersionNumber(planId: UUID): Int

    suspend fun insertVersion(version: PlanVersion): PlanVersion

    suspend fun findVersion(planId: UUID, versionId: UUID): PlanVersion?

    suspend fun replaceDraft(version: PlanVersion, expectedVersion: Long): PlanVersion?

    suspend fun markPublished(version: PlanVersion, expectedVersion: Long): PlanVersion?

    suspend fun markRetired(version: PlanVersion, expectedVersion: Long): PlanVersion?

    suspend fun retireOtherPublished(planId: UUID, exceptVersionId: UUID, by: String, now: Instant): Int

    suspend fun listDefinitions(): List<EntitlementDefinition>
}