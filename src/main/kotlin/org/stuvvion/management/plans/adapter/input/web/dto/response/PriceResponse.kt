package org.stuvvion.management.plans.adapter.input.web.dto.response

data class PriceResponse(
    val currency: String,
    val amountMinor: Long,
    val chargeType: String,
    val period: String?
)