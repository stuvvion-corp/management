package org.stuvvion.management.entitlements.api

import java.util.UUID

interface EffectiveGrantsApi {
    suspend fun intGrants(organizationId: UUID, appKey: String): Map<String, Long>
}