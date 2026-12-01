package org.stuvvion.management.plans.domain.model

import org.stuvvion.management.shared.domain.exception.InvalidInputException

@JvmInline
value class EntitlementKey private constructor(val value: String) {
    companion object {
        private val PATTERN = Regex("^[a-z][a-z0-9_]*(?:\\.[a-z][a-z0-9_]*)+$")

        fun of(raw: String): EntitlementKey {
            val normalized = raw.trim()
            if (normalized.length > 100 || !PATTERN.matches(normalized)) {
                throw InvalidInputException("invalid entitlement key")
            }
            return EntitlementKey(normalized)
        }

        fun fromTrusted(value: String): EntitlementKey = EntitlementKey(value)
    }
}