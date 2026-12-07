package org.stuvvion.management.metrics.application.port.output

import java.time.Instant
import org.stuvvion.management.metrics.domain.model.CountBy
import org.stuvvion.management.metrics.domain.model.MoneyBucket
import org.stuvvion.management.metrics.domain.model.UsageBucket

/** Read-only aggregates. Everything is computed by the database, never by paging rows into memory. */
interface MetricsReader {
    suspend fun organizationsByStatus(): List<CountBy>
    suspend fun subscriptionsByStatus(): List<CountBy>
    suspend fun invoices(period: String): List<MoneyBucket>
    suspend fun payments(from: Instant, to: Instant): List<MoneyBucket>
    suspend fun usage(period: String): List<UsageBucket>
}
