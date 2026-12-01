package org.stuvvion.management.plans.domain.model

data class RawGrant(
    val key: EntitlementKey,
    val value: GrantValue
)