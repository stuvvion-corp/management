package org.stuvvion.management.organizations.application.result

import org.stuvvion.management.organizations.application.query.OrganizationCursor
import org.stuvvion.management.organizations.domain.model.Organization

data class OrganizationPage(
    val items: List<Organization>,
    val next: OrganizationCursor?
)