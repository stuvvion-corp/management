package org.stuvvion.management.plans.domain.model

import org.stuvvion.management.shared.domain.exception.InvalidInputException

object AppKey {
    private val PATTERN = Regex("^[a-z][a-z0-9-]{1,39}$")

    fun require(raw: String): String {
        val value = raw.trim()
        if (!PATTERN.matches(value)) throw InvalidInputException("invalid application key")
        return value
    }
}