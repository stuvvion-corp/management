package org.stuvvion.management.organizations.application.port.input

import java.util.UUID
import org.stuvvion.management.organizations.domain.model.Organization

interface GetOrganization {
    suspend fun get(id: UUID): Organization
}