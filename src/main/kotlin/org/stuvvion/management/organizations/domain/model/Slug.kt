package org.stuvvion.management.organizations.domain.model

import org.stuvvion.management.shared.domain.exception.InvalidInputException

@JvmInline
value class Slug private constructor(val value: String) {
    companion object {
        private val PATTERN = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")

        fun of(raw: String): Slug {
            val normalized = raw.trim().lowercase()
            if (!PATTERN.matches(normalized)) {
                throw InvalidInputException("slug must be 1-63 chars of a-z, 0-9 and '-', not starting or ending with '-'")
            }
            return Slug(normalized)
        }

        fun fromTrusted(value: String): Slug = Slug(value)
    }
}