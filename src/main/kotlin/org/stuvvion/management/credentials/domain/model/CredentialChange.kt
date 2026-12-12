package org.stuvvion.management.credentials.domain.model

import java.time.Instant
import java.util.UUID

enum class CredentialChangeAction { SET, CLEAR }

/**
 * Immutable history entry (append-only table: the application role can only INSERT and SELECT, and a trigger rejects UPDATE and
 * DELETE). For secrets only the masked [hint] is kept, never the value; for plain settings [valuePreview] keeps the new value.
 */
data class CredentialChange(
    val id: UUID,
    val key: String,
    val action: CredentialChangeAction,
    val version: Long,
    val actorId: String,
    val reason: String,
    val hint: String?,
    val valuePreview: String?,
    val correlationId: String?,
    val occurredAt: Instant,
)
