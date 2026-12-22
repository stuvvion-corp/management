package org.stuvvion.management.observability.application.port.output

import java.time.Instant
import org.stuvvion.management.observability.domain.model.ApiHealth
import org.stuvvion.management.observability.domain.model.RecordedRequest
import org.stuvvion.management.observability.domain.model.RequestLog
import org.stuvvion.management.observability.domain.model.StatusRange

interface RequestLogStore {
    suspend fun insert(logs: List<RequestLog>)
    suspend fun health(from: Instant, to: Instant, bucket: String, top: Int): ApiHealth
    suspend fun list(from: Instant, status: StatusRange?, before: Long?, limit: Int): List<RecordedRequest>
    /** Borra registros anteriores a [before], por lotes. */
    suspend fun prune(before: Instant)
}
