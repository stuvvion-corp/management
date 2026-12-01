package org.stuvvion.management.plans.application.service

import org.stuvvion.management.plans.application.port.input.ListEntitlementDefinitions
import org.stuvvion.management.plans.application.port.output.PlanRepository
import org.stuvvion.management.plans.domain.model.EntitlementDefinition

class EntitlementDefinitionService(private val repository: PlanRepository) : ListEntitlementDefinitions {
    override suspend fun list(): List<EntitlementDefinition> = repository.listDefinitions()
}
