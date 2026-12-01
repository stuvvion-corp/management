package org.stuvvion.management.usage.adapter.output.access

import java.util.UUID
import org.stuvvion.management.entitlements.api.EffectiveGrantsApi
import org.stuvvion.management.usage.application.port.output.IncludedQuantities

class EntitlementIncludedQuantities(private val grants: EffectiveGrantsApi) : IncludedQuantities {
    override suspend fun includedFor(organizationId: UUID, appKey: String): Map<String, Long> =
        grants.intGrants(organizationId, appKey)
}