package org.stuvvion.management.plans.application.port.input

import org.stuvvion.management.plans.domain.model.EntitlementDefinition

interface ListEntitlementDefinitions {
    suspend fun list(): List<EntitlementDefinition>
}