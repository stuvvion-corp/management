package org.stuvvion.management.entitlements.adapter.output.cache

import java.util.UUID

data class EntitlementCacheKey(
    val organizationId: UUID,
    val appKey: String
)
