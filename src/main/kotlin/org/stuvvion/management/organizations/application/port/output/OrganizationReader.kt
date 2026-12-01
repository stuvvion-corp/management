package org.stuvvion.management.organizations.application.port.output

import java.util.UUID
import org.stuvvion.management.organizations.application.query.ListOrganizationsQuery
import org.stuvvion.management.organizations.domain.model.Organization

interface OrganizationReader {
    suspend fun findById(id: UUID): Organization?

    suspend fun list(query: ListOrganizationsQuery): List<Organization>

    suspend fun evict(id: UUID)
}