package org.stuvvion.management.entitlements.application.service

import java.util.UUID
import org.stuvvion.management.entitlements.api.EffectiveGrantsApi
import org.stuvvion.management.entitlements.application.port.input.GetEffectiveEntitlements
import org.stuvvion.management.entitlements.domain.model.Caller
import org.stuvvion.management.shared.domain.exception.NotFoundException

class EffectiveGrantsApiImpl(private val entitlements: GetEffectiveEntitlements) : EffectiveGrantsApi {
    override suspend fun intGrants(organizationId: UUID, appKey: String): Map<String, Long> =
        try {
            entitlements.get(Caller.Platform, organizationId, appKey).grants
                .mapNotNull { g -> g.intValue?.let { g.key to it } }.toMap()
        } catch (e: NotFoundException) {
            emptyMap()
        }
}