package org.stuvvion.management.audit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest
import org.stuvvion.management.audit.application.port.output.AuditPartitionStore
import org.stuvvion.management.audit.application.service.AuditPartitionService
import org.stuvvion.management.shared.domain.exception.InvalidInputException

class AuditPartitionServiceTest {
    private class FakePartitions : AuditPartitionStore {
        var calledWith: Int? = null
        override suspend fun ensureUpcoming(monthsAhead: Int): Int { calledWith = monthsAhead; return 2 }
    }

    @Test
    fun `delegates a valid horizon`() = runTest {
        val store = FakePartitions()
        assertEquals(2, AuditPartitionService(store).ensureUpcoming(6))
        assertEquals(6, store.calledWith)
    }

    @Test
    fun `rejects out of range horizons without touching the store`() = runTest {
        val store = FakePartitions()
        val service = AuditPartitionService(store)
        assertFailsWith<InvalidInputException> { service.ensureUpcoming(-1) }
        assertFailsWith<InvalidInputException> { service.ensureUpcoming(37) }
        assertEquals(null, store.calledWith)
    }
}
