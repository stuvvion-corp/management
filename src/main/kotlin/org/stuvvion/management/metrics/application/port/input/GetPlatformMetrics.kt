package org.stuvvion.management.metrics.application.port.input

import org.stuvvion.management.metrics.domain.model.MetricsSection
import org.stuvvion.management.metrics.domain.model.PlatformMetrics

interface GetPlatformMetrics {
    /** `period` is `YYYY-MM` (UTC) or null for the current month. Only the requested sections are queried. */
    suspend fun get(period: String?, sections: Set<MetricsSection>): PlatformMetrics
}
