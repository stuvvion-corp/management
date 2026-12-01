package org.stuvvion.management.organizations.application.port.input

import org.stuvvion.management.organizations.application.query.ListOrganizationsQuery
import org.stuvvion.management.organizations.application.result.OrganizationPage

interface ListOrganizations {
    suspend fun list(query: ListOrganizationsQuery): OrganizationPage
}