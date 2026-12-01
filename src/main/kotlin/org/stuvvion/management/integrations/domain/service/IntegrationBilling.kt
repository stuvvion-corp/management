package org.stuvvion.management.integrations.domain.service

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import org.stuvvion.management.integrations.api.model.IntegrationCharge
import org.stuvvion.management.integrations.domain.model.ChargeableInstall
import org.stuvvion.management.integrations.domain.model.PricingModel

object IntegrationBilling {
    /** Métrica de `usage` en la que la app reporta el consumo de una integración. */
    fun usageMetric(integrationKey: String, usageUnit: String) = "integration.$integrationKey.$usageUnit"

    fun usage(installs: List<ChargeableInstall>, periodStart: Instant, periodEnd: Instant, consumed: Map<String, BigDecimal>): List<IntegrationCharge> =
        installs.filter {
            it.terms.pricingModel == PricingModel.USAGE && it.terms.usagePriceMinor > 0 && !it.terms.usageUnit.isNullOrBlank() &&
                it.activatedAt < periodEnd && (it.disabledAt == null || it.disabledAt >= periodStart) // el consumo cuenta desde la activación
        }.mapNotNull {
            val unit = it.terms.usageUnit!!
            val metric = usageMetric(it.integrationKey, unit)
            val billable = (consumed[metric] ?: BigDecimal.ZERO).subtract(BigDecimal(it.terms.includedUnits))
            if (billable.signum() <= 0) return@mapNotNull null
            val amount = billable.multiply(BigDecimal(it.terms.usagePriceMinor)).setScale(0, RoundingMode.UP).longValueExact()
            if (amount <= 0) null else IntegrationCharge(it.installId, it.integrationKey, it.terms.currency, amount, metric, unit, billable, it.terms.usagePriceMinor)
        }

    fun recurring(installs: List<ChargeableInstall>, periodStart: Instant, periodEnd: Instant): List<IntegrationCharge> =
        installs.filter {
            it.terms.pricingModel == PricingModel.RECURRING && it.terms.recurringFeeMinor > 0 &&
                it.activatedAt < periodStart &&                         // el mes de activación lo cubre el pago de activación
                (it.disabledAt == null || it.disabledAt >= periodEnd)   // desactivada dentro del periodo → no se factura (sin prorrateo)
        }.map { IntegrationCharge(it.installId, it.integrationKey, it.terms.currency, it.terms.recurringFeeMinor) }
}
