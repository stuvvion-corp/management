package org.stuvvion.management.plans.domain.model

data class EntitlementGrant(
    val key: EntitlementKey,
    val type: EntitlementType,
    val value: GrantValue
)