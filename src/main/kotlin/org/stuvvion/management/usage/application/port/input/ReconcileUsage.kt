package org.stuvvion.management.usage.application.port.input

import org.stuvvion.management.usage.domain.model.UsageDiscrepancy

interface ReconcileUsage {
    suspend fun reconcile(period: String): List<UsageDiscrepancy>
}