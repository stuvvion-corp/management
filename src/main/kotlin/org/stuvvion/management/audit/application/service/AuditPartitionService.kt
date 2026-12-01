package org.stuvvion.management.audit.application.service

import org.stuvvion.management.audit.application.port.input.MaintainAuditPartitions
import org.stuvvion.management.audit.application.port.output.AuditPartitionStore
import org.stuvvion.management.shared.domain.exception.InvalidInputException

class AuditPartitionService(private val store: AuditPartitionStore) : MaintainAuditPartitions {
    override suspend fun ensureUpcoming(monthsAhead: Int): Int {
        if (monthsAhead !in 0..MAX_MONTHS) throw InvalidInputException("monthsAhead must be between 0 and $MAX_MONTHS")
        return store.ensureUpcoming(monthsAhead)
    }

    private companion object {
        const val MAX_MONTHS = 36
    }
}