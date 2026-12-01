package org.stuvvion.management.integrations.adapter.input.web.dto.response

import java.util.UUID

data class IntegrationResponse(
    val id: UUID,
    val key: String,
    val name: String,
    val description: String?,
    val appKeys: List<String>,
    val terms: TermsResponse,
    val entitlementKey: String?,
    val status: String,
    val version: Long,
)
