package org.stuvvion.management.metrics.application.port.output

import java.util.UUID
import org.stuvvion.management.metrics.domain.model.ClientBilling
import org.stuvvion.management.metrics.domain.model.ClientUsage
import org.stuvvion.management.metrics.domain.model.PaymentContext
import java.time.Instant
import org.stuvvion.management.metrics.domain.model.CountBy
import org.stuvvion.management.metrics.domain.model.MoneyBucket
import org.stuvvion.management.metrics.domain.model.UsageBucket

/** Read-only aggregates. Everything is computed by the database, never by paging rows into memory. */
interface MetricsReader {
    suspend fun clientUsage(period: String): List<ClientUsage>
    suspend fun clientBilling(period: String): List<ClientBilling>
    suspend fun paymentContexts(paymentIds: List<UUID>): List<PaymentContext>
    suspend fun organizationsByStatus(): List<CountBy>
    suspend fun subscriptionsByStatus(): List<CountBy>
    suspend fun invoices(period: String): List<MoneyBucket>
    suspend fun payments(from: Instant, to: Instant): List<MoneyBucket>
    suspend fun usage(period: String): List<UsageBucket>
}
