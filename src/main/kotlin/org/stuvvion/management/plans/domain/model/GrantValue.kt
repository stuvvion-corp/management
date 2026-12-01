package org.stuvvion.management.plans.domain.model

sealed interface GrantValue {
    data class IntValue(
        val value: Long
    ) : GrantValue

    data class BoolValue(
        val value: Boolean
    ) : GrantValue
}
