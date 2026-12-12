package org.stuvvion.management.credentials.api

/**
 * One configurable value of an integration (e.g. `resend.api_key`). Each integration declares its own definitions through a
 * [CredentialContributor]; the credentials module only stores, encrypts and audits them. Adding a provider never touches this module.
 *
 * @property bootstrapProperty Spring property read when no value was saved from Manager (normally bound to an `.env` variable).
 * @property envVar name of the `.env` variable behind [bootstrapProperty], shown to administrators as a hint.
 */
data class CredentialDefinition(
    val key: String,
    val integration: String,
    val label: String,
    val description: String = "",
    val secret: Boolean,
    val bootstrapProperty: String? = null,
    val envVar: String? = null,
    val allowedValues: List<String> = emptyList(),
    val pattern: Regex? = null,
    val maxLength: Int = 4096,
) {
    init {
        require(KEY.matches(key)) { "invalid credential key: $key" }
        require(INTEGRATION.matches(integration)) { "invalid integration: $integration" }
    }

    /** Validation of a new value; returns the reason when it is not acceptable. */
    fun rejection(value: String): String? = when {
        value.isEmpty() -> "value is empty"
        value.length > maxLength -> "value is too long"
        value.any { it == '\u0000' } -> "value contains invalid characters"
        allowedValues.isNotEmpty() && value !in allowedValues -> "value must be one of ${allowedValues.joinToString(", ")}"
        pattern != null && !pattern.matches(value) -> "value has an invalid format"
        else -> null
    }

    companion object {
        val KEY = Regex("^[a-z0-9][a-z0-9._-]{1,99}$")
        private val INTEGRATION = Regex("^[a-z0-9][a-z0-9_-]{1,39}$")
    }
}
