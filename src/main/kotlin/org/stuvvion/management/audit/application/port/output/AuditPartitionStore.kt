package org.stuvvion.management.audit.application.port.output

interface AuditPartitionStore {
    suspend fun ensureUpcoming(monthsAhead: Int): Int
}
