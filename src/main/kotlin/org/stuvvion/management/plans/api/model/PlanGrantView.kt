package org.stuvvion.management.plans.api.model

data class PlanGrantView(
    val key: String,
    val type: String,
    val intValue: Long?,
    val boolValue: Boolean?
)