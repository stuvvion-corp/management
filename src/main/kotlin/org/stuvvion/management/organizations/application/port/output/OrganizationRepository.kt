package org.stuvvion.management.organizations.application.port.output

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.organizations.domain.model.Organization
import org.stuvvion.management.organizations.domain.model.OrganizationStatus

interface OrganizationRepository {
    suspend fun findById(id: UUID): Organization?

    suspend fun insert(organization: Organization): Organization

    suspend fun updateStatus(id: UUID, status: OrganizationStatus, expectedVersion: Long, now: Instant): Organization?
}