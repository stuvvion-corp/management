package org.stuvvion.management.integrations.adapter.input.web.dto.response

data class CatalogEntryResponse(val integration: IntegrationResponse, val eligible: Boolean, val reason: String?, val installed: Boolean)
