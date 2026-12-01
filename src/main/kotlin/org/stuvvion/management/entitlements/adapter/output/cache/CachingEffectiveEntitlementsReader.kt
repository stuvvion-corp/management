package org.stuvvion.management.entitlements.adapter.output.cache

import java.util.UUID
import org.stuvvion.management.entitlements.application.port.output.EffectiveEntitlementsReader
import org.stuvvion.management.entitlements.domain.model.EffectiveEntitlements
import org.stuvvion.management.shared.adapter.cache.ReactiveCache

class CachingEffectiveEntitlementsReader(
    private val delegate: EffectiveEntitlementsReader,
    private val cache: ReactiveCache<EntitlementCacheKey, EffectiveEntitlements>,
) : EffectiveEntitlementsReader {

    override suspend fun find(organizationId: UUID, appKey: String): EffectiveEntitlements? =
        cache.getOrLoad(EntitlementCacheKey(organizationId, appKey)) { delegate.find(organizationId, appKey) }

    override suspend fun evict(organizationId: UUID, appKey: String) {
        cache.invalidate(EntitlementCacheKey(organizationId, appKey))
        delegate.evict(organizationId, appKey)
    }
}
