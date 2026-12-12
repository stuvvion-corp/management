package org.stuvvion.management.credentials.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

/** Secrets are never returned: [value] is null for them and [masked] shows at most the last four characters. */
data class CredentialResponse(
    val key: String,
    val integration: String,
    val label: String,
    val description: String,
    val secret: Boolean,
    val source: String,
    val configured: Boolean,
    val value: String?,
    val masked: String?,
    val envVar: String?,
    val allowedValues: List<String>,
    val version: Long,
    val updatedBy: String?,
    val updatedAt: Instant?,
)

data class CredentialChangeResponse(
    val id: UUID,
    val key: String,
    val action: String,
    val version: Long,
    val actorId: String,
    val reason: String,
    val masked: String?,
    val value: String?,
    val correlationId: String?,
    val occurredAt: Instant,
)

data class CredentialChangePageResponse(val items: List<CredentialChangeResponse>, val nextCursor: String?)
