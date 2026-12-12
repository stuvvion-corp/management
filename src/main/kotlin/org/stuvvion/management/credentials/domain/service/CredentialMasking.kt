package org.stuvvion.management.credentials.domain.service

object CredentialMasking {
    /** Last four characters, only when the value is long enough for that not to reveal it (API keys, tokens). */
    fun hint(value: String): String? = if (value.length >= MIN_LENGTH_FOR_HINT) value.takeLast(4) else null

    fun masked(hint: String?): String = if (hint == null) "••••••••" else "••••••••$hint"

    private const val MIN_LENGTH_FOR_HINT = 16
}
