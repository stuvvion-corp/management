package org.stuvvion.management.integrations.application.service

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.integrations.api.IntegrationChargesApi
import org.stuvvion.management.integrations.api.model.IntegrationCharge
import org.stuvvion.management.integrations.application.port.output.ChargeableInstallReader
import org.stuvvion.management.integrations.domain.service.IntegrationBilling

class IntegrationChargesService(private val reader: ChargeableInstallReader) : IntegrationChargesApi {
    override suspend fun recurringCharges(organizationId: UUID, appKey: String, periodStart: Instant, periodEnd: Instant): List<IntegrationCharge> =
        IntegrationBilling.recurring(reader.activeDuring(organizationId, appKey, periodStart, periodEnd), periodStart, periodEnd)

    override suspend fun usageCharges(
        organizationId: UUID, appKey: String, periodStart: Instant, periodEnd: Instant, consumedByMetric: Map<String, java.math.BigDecimal>,
    ): List<IntegrationCharge> =
        if (consumedByMetric.isEmpty()) emptyList()
        else IntegrationBilling.usage(reader.activeDuring(organizationId, appKey, periodStart, periodEnd), periodStart, periodEnd, consumedByMetric)
}
