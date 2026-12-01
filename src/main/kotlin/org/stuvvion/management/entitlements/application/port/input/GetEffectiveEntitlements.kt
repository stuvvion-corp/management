package org.stuvvion.management.entitlements.application.port.input

import java.util.UUID
import org.stuvvion.management.entitlements.domain.model.Caller
import org.stuvvion.management.entitlements.domain.model.EffectiveEntitlements

interface GetEffectiveEntitlements {
    suspend fun get(caller: Caller, organizationId: UUID, appKey: String?): EffectiveEntitlements
}