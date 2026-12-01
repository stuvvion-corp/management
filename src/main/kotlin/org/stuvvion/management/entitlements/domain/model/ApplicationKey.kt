package org.stuvvion.management.entitlements.domain.model

import org.stuvvion.management.shared.domain.exception.InvalidInputException

object ApplicationKey {
    private val PATTERN = Regex("^[a-z][a-z0-9-]{1,39}$")

    fun require(raw: String): String {
        val value = raw.trim()
        if (!PATTERN.matches(value)) throw InvalidInputException("invalid application key")
        return value
    }
}