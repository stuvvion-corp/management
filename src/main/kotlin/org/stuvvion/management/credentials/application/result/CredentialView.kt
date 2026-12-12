package org.stuvvion.management.credentials.application.result

import java.time.Instant
import org.stuvvion.management.credentials.api.CredentialDefinition
import org.stuvvion.management.credentials.domain.model.CredentialSource

/** What administrators may see. [value] is only filled for non-secret settings; secrets expose at most a masked [hint]. */
data class CredentialView(
    val definition: CredentialDefinition,
    val source: CredentialSource,
    val configured: Boolean,
    val value: String?,
    val masked: String?,
    val version: Long,
    val updatedBy: String?,
    val updatedAt: Instant?,
)
