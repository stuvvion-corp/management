package org.stuvvion.management.integrations.adapter.input.web.dto.response

data class TermsResponse(
    val pricingModel: String,
    val currency: String,
    val activationFeeMinor: Long,
    val recurringFeeMinor: Long,
    val usageUnit: String?,
    val usagePriceMinor: Long,
    val includedUnits: Long,
    val requiresPayment: Boolean,
)
