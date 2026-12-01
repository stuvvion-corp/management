package org.stuvvion.management.plans.application.command

data class VersionContentCommand(
    val price: PriceInput,
    val grants: List<GrantInput>
)