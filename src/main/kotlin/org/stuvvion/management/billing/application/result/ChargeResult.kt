package org.stuvvion.management.billing.application.result

data class ChargeResult(
    val success: Boolean,
    val reference: String?
)
