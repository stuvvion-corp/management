package org.stuvvion.management.observability

import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking
import org.stuvvion.management.observability.application.port.output.RequestLogStore
import org.stuvvion.management.observability.application.service.RequestLogBuffer
import org.stuvvion.management.observability.domain.model.ApiHealth
import org.stuvvion.management.observability.domain.model.Caller
import org.stuvvion.management.observability.domain.model.Period
import org.stuvvion.management.observability.domain.model.RecordedRequest
import org.stuvvion.management.observability.domain.model.RequestLog
import org.stuvvion.management.observability.domain.model.StatusRange
import org.stuvvion.management.shared.domain.exception.InvalidInputException

class ObservabilityTest {
    private class Recording : RequestLogStore {
        val batches = mutableListOf<Int>()
        override suspend fun insert(logs: List<RequestLog>) { batches += logs.size }
        override suspend fun health(from: Instant, to: Instant, bucket: String, top: Int) = ApiHealth(0, 0, 0, 0, 0, emptyList(), emptyList(), emptyList())
        override suspend fun list(from: Instant, status: StatusRange?, before: Long?, limit: Int) = emptyList<RecordedRequest>()
        override suspend fun prune(before: Instant) {}
    }
    private val entry = RequestLog(UUID.randomUUID(), Caller.SERVICE, "stuvgraph", null, "GET", "/api/v1/plans", 200, 5, null, Instant.EPOCH)

    @Test fun `period and status are validated`() {
        assertEquals(Period.WEEK, Period.of(null))
        assertEquals(StatusRange(500, 599), StatusRange.of("5xx"))
        assertEquals(StatusRange(404, 404), StatusRange.of("404"))
        listOf("9xx", "abc", "42").forEach { assertFailsWith<InvalidInputException>(it) { StatusRange.of(it) } }
        assertFailsWith<InvalidInputException> { Period.of("1y") }
    }

    @Test fun `requests are saved in batches and never wait for the database`() = runBlocking<Unit> {
        val repo = Recording()
        val buffer = RequestLogBuffer(repo)
        repeat(12_000) { buffer.record(entry) }          // más de lo que cabe: se descartan, no se bloquea
        buffer.flush(4_000)
        assertEquals(10_000, repo.batches.sum())
        assertEquals(listOf(4_000, 4_000, 2_000), repo.batches)
    }
}
