package org.stuvvion.management.organizations.adapter.input.web.dto.response

data class OrganizationPageResponse(
    val items: List<OrganizationResponse>,
    val nextCursor: String?
)