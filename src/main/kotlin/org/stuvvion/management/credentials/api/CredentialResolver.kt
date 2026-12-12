package org.stuvvion.management.credentials.api

/**
 * Published API: effective value of a credential. A value saved from Manager wins; otherwise the bootstrap value from the
 * environment (`.env`) is used. Values are cached for a few seconds, so a change made in Manager reaches every instance quickly
 * without a restart. Never log what this returns.
 */
fun interface CredentialResolver {
    suspend fun get(key: String): String?
}
