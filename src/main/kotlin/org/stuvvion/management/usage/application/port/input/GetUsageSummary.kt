package org.stuvvion.management.usage.application.port.input

import java.util.UUID
import org.stuvvion.management.usage.domain.model.UsageCaller
import org.stuvvion.management.usage.domain.model.UsageSummary

interface GetUsageSummary {
    suspend fun summary(caller: UsageCaller, organizationId: UUID, appKey: String, period: String): UsageSummary
}