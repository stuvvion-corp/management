package org.stuvvion.management.audit.application.port.input

/** Use case: ensure that the monthly audit partitions for the coming months exist. */
interface MaintainAuditPartitions {
    /** @return the number of partitions created (0 if they already existed). */
    suspend fun ensureUpcoming(monthsAhead: Int): Int
}
