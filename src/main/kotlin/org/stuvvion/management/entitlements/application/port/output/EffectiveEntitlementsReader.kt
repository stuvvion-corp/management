package org.stuvvion.management.entitlements.application.port.output

import java.util.UUID
import org.stuvvion.management.entitlements.domain.model.EffectiveEntitlements

interface EffectiveEntitlementsReader {
    suspend fun find(organizationId: UUID, appKey: String): EffectiveEntitlements?

    suspend fun evict(organizationId: UUID, appKey: String)
}