package org.stuvvion.management.entitlements.domain.model

data class EffectiveGrant(
    val key: String,
    val type: String,
    val intValue: Long?,
    val boolValue: Boolean?
)