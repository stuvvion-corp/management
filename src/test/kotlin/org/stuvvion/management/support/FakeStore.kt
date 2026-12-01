package org.stuvvion.management.support

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.organizations.application.port.output.OrganizationReader
import org.stuvvion.management.organizations.application.port.output.OrganizationRepository
import org.stuvvion.management.organizations.application.query.ListOrganizationsQuery
import org.stuvvion.management.organizations.domain.model.Organization
import org.stuvvion.management.organizations.domain.model.OrganizationStatus
import org.stuvvion.management.shared.domain.exception.ConflictException

internal class FakeStore : OrganizationRepository, OrganizationReader {
    val rows = linkedMapOf<UUID, Organization>()
    val evicted = mutableListOf<UUID>()

    override suspend fun findById(id: UUID) = rows[id]
    override suspend fun insert(organization: Organization): Organization {
        if (rows.values.any { it.slug == organization.slug }) throw ConflictException("slug already in use")
        rows[organization.id] = organization
        return organization
    }
    override suspend fun updateStatus(id: UUID, status: OrganizationStatus, expectedVersion: Long, now: Instant): Organization? {
        val cur = rows[id] ?: return null
        if (cur.version != expectedVersion) return null
        return cur.copy(status = status, updatedAt = now, version = cur.version + 1).also { rows[id] = it }
    }
    override suspend fun list(query: ListOrganizationsQuery) =
        rows.values.sortedByDescending { it.createdAt }.take(query.limit)
    override suspend fun evict(id: UUID) { evicted += id }
}
