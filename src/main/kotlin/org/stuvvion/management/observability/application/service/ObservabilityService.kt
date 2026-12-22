package org.stuvvion.management.observability.application.service

import java.time.Clock
import java.time.Duration
import org.stuvvion.management.observability.application.port.input.QueryObservability
import org.stuvvion.management.observability.application.port.output.BusinessHealthReader
import org.stuvvion.management.observability.application.port.output.RequestLogStore
import org.stuvvion.management.observability.application.result.Overview
import org.stuvvion.management.observability.application.result.RequestPage
import org.stuvvion.management.observability.domain.model.Period
import org.stuvvion.management.observability.domain.model.StatusRange

class ObservabilityService(private val requests: RequestLogStore, private val business: BusinessHealthReader, private val clock: Clock) : QueryObservability {

    override suspend fun overview(period: Period): Overview {
        val to = clock.instant()
        val from = to.minus(period.length)
        return Overview(
            period, from, business.attention(to.minus(LATE_AFTER)), business.payments(from, to), business.payments(from.minus(period.length), from),
            business.taxDocuments(from, to), requests.health(from, to, period.bucket, TOP),
        )
    }

    override suspend fun requests(period: Period, status: StatusRange?, before: Long?, limit: Int): RequestPage {
        val size = limit.coerceIn(1, 200)
        val rows = requests.list(clock.instant().minus(period.length), status, before, size + 1)
        return RequestPage(rows.take(size), if (rows.size > size) rows[size - 1].id else null)
    }

    private companion object {
        const val TOP = 10
        /** Los procesos automáticos reintentan cada pocos minutos: pasada una hora ya no es una espera normal. */
        val LATE_AFTER: Duration = Duration.ofHours(1)
    }
}
