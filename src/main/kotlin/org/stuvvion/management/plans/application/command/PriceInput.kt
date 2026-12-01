package org.stuvvion.management.plans.application.command

data class PriceInput(
    val currency: String,
    val amountMinor: Long,
    val chargeType: String,
    val period: String?
)