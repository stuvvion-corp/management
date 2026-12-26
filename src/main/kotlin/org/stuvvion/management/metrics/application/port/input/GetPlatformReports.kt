package org.stuvvion.management.metrics.application.port.input

import java.util.UUID
import org.stuvvion.management.metrics.domain.model.ClientBilling
import org.stuvvion.management.metrics.domain.model.ClientUsage
import org.stuvvion.management.metrics.domain.model.PaymentContext

interface GetPlatformReports {
    suspend fun usage(period: String?): List<ClientUsage>
    suspend fun billing(period: String?): List<ClientBilling>
    suspend fun paymentContexts(paymentIds: List<UUID>): List<PaymentContext>
}
