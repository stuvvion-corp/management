package org.stuvvion.management.integrations.application.command

import org.stuvvion.management.integrations.domain.model.PricingModel

data class CreateIntegrationCommand(
    val key: String,
    val name: String,
    val description: String?,
    val appKeys: Set<String>,
    val pricingModel: PricingModel,
    val currency: String,
    val activationFeeMinor: Long,
    val recurringFeeMinor: Long,
    val usageUnit: String?,
    val usagePriceMinor: Long,
    val includedUnits: Long,
    val entitlementKey: String?,
)
