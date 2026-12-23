package org.stuvvion.management.observability.application.port.input

import org.stuvvion.management.observability.application.result.Overview
import org.stuvvion.management.observability.application.result.RequestPage
import org.stuvvion.management.observability.domain.model.Period
import org.stuvvion.management.observability.domain.model.StatusRange

interface QueryObservability {
    suspend fun overview(period: Period): Overview
    suspend fun requests(period: Period, status: StatusRange?, before: Long?, limit: Int): RequestPage
}
