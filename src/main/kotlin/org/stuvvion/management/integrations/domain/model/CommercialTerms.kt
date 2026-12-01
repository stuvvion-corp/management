package org.stuvvion.management.integrations.domain.model

/** Condiciones económicas en unidades menores. Es lo que se muestra ANTES de activar y lo que se congela al solicitar. */
data class CommercialTerms(
    val pricingModel: PricingModel,
    val currency: String,
    val activationFeeMinor: Long,
    val recurringFeeMinor: Long,
    val usageUnit: String?,
    val usagePriceMinor: Long,
    val includedUnits: Long,
) {
    /** true si activar exige una autorización comercial (pago) previa. */
    val requiresPayment: Boolean get() = when (pricingModel) {
        PricingModel.FREE -> false
        PricingModel.ONE_TIME -> activationFeeMinor > 0
        PricingModel.RECURRING -> activationFeeMinor > 0 || recurringFeeMinor > 0
        PricingModel.USAGE -> activationFeeMinor > 0
    }
}
