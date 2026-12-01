package org.stuvvion.management.organizations.adapter.output.cache

import java.util.UUID
import org.stuvvion.management.organizations.application.port.output.OrganizationReader
import org.stuvvion.management.organizations.application.query.ListOrganizationsQuery
import org.stuvvion.management.organizations.domain.model.Organization
import org.stuvvion.management.shared.adapter.cache.ReactiveCache

class CachingOrganizationReader(
    private val delegate: OrganizationReader,
    private val cache: ReactiveCache<UUID, Organization>,
) : OrganizationReader {
    override suspend fun findById(id: UUID): Organization? = cache.getOrLoad(id) { delegate.findById(id) }

    override suspend fun list(query: ListOrganizationsQuery): List<Organization> = delegate.list(query)

    override suspend fun evict(id: UUID) {
        cache.invalidate(id)
        delegate.evict(id)
    }
}