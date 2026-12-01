package org.stuvvion.management.organizations.application.query

import org.stuvvion.management.organizations.domain.model.OrganizationStatus

data class ListOrganizationsQuery(
    val status: OrganizationStatus?,
    val cursor: OrganizationCursor?,
    val limit: Int,
)