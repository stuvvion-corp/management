package org.stuvvion.management.plans.application.command

data class GrantInput(
    val key: String,
    val intValue: Long?,
    val boolValue: Boolean?
)