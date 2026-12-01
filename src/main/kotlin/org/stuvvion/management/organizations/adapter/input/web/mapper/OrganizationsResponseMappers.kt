package org.stuvvion.management.organizations.adapter.input.web.mapper

import org.stuvvion.management.organizations.adapter.input.web.dto.response.OrganizationResponse
import org.stuvvion.management.organizations.domain.model.Organization

internal fun Organization.toResponse() = OrganizationResponse(id, slug.value, name, status, createdAt, updatedAt, version)