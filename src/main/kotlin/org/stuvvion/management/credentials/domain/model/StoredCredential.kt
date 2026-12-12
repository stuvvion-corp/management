package org.stuvvion.management.credentials.domain.model

import java.time.Instant

/**
 * A value saved from Manager. For secrets [value] is ciphertext (never the clear value) and [hint] holds at most the last
 * four characters, for masked display.
 */
data class StoredCredential(
    val key: String,
    val secret: Boolean,
    val value: String,
    val keyId: String?,
    val hint: String?,
    val version: Long,
    val updatedBy: String,
    val updatedAt: Instant,
)
