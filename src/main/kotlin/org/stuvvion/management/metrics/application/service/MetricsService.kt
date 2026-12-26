package org.stuvvion.management.metrics.application.service

import java.util.UUID
import org.stuvvion.management.metrics.application.port.input.GetPlatformReports
import java.time.Clock
import java.time.YearMonth
import java.time.ZoneOffset
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.stuvvion.management.metrics.application.port.input.GetPlatformMetrics
import org.stuvvion.management.metrics.application.port.output.MetricsReader
import org.stuvvion.management.metrics.domain.model.MetricsSection
import org.stuvvion.management.metrics.domain.model.PlatformMetrics
import org.stuvvion.management.shared.domain.exception.InvalidInputException

class MetricsService(private val reader: MetricsReader, private val clock: Clock) : GetPlatformMetrics, GetPlatformReports {

    override suspend fun usage(period: String?) = reader.clientUsage(month(period).toString())
    override suspend fun billing(period: String?) = reader.clientBilling(month(period).toString())
    override suspend fun paymentContexts(paymentIds: List<UUID>) =
        if (paymentIds.isEmpty()) emptyList() else reader.paymentContexts(paymentIds.take(200))

    private fun month(period: String?): YearMonth =
        period?.let { runCatching { YearMonth.parse(it) }.getOrNull() ?: throw InvalidInputException("period must be YYYY-MM") }
            ?: YearMonth.now(clock.withZone(ZoneOffset.UTC))

    override suspend fun get(period: String?, sections: Set<MetricsSection>): PlatformMetrics {
        val ym = month(period)
        val key = ym.toString()
        val from = ym.atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC)
        val to = ym.plusMonths(1).atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC)
        return coroutineScope {
            val orgs = if (MetricsSection.ORGANIZATIONS in sections) async { reader.organizationsByStatus() } else null
            val subs = if (MetricsSection.SUBSCRIPTIONS in sections) async { reader.subscriptionsByStatus() } else null
            val inv = if (MetricsSection.BILLING in sections) async { reader.invoices(key) } else null
            val pay = if (MetricsSection.PAYMENTS in sections) async { reader.payments(from, to) } else null
            val use = if (MetricsSection.USAGE in sections) async { reader.usage(key) } else null
            PlatformMetrics(key, clock.instant(), orgs?.await(), subs?.await(), inv?.await(), pay?.await(), use?.await())
        }
    }
}
