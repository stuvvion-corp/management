package org.stuvvion.management.plans.domain.model

import org.stuvvion.management.shared.domain.exception.InvalidInputException

@JvmInline
value class PlanKey private constructor(val value: String) {
    companion object {
        private val PATTERN = Regex("^[a-z][a-z0-9-]{1,39}$")

        fun of(raw: String): PlanKey {
            val normalized = raw.trim().lowercase()
            if (!PATTERN.matches(normalized)) {
                throw InvalidInputException("plan key must be 2-40 chars of a-z, 0-9 and '-', starting with a letter")
            }
            return PlanKey(normalized)
        }

        fun fromTrusted(value: String): PlanKey = PlanKey(value)
    }
}