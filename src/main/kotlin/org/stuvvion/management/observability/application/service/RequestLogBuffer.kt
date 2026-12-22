package org.stuvvion.management.observability.application.service

import java.time.Instant
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicLong
import org.slf4j.LoggerFactory
import org.stuvvion.management.observability.application.port.output.RequestLogStore
import org.stuvvion.management.observability.domain.model.RequestLog

/**
 * Cola en memoria entre la petición y la base: registrar nunca espera ni hace fallar una petición. Si la base no da abasto se
 * descartan registros (con aviso en el log), no peticiones.
 */
class RequestLogBuffer(private val store: RequestLogStore) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val queue = ArrayBlockingQueue<RequestLog>(10_000)
    private val dropped = AtomicLong()

    fun record(entry: RequestLog) { if (!queue.offer(entry)) dropped.incrementAndGet() }

    suspend fun flush(batch: Int = 500) {
        dropped.getAndSet(0).takeIf { it > 0 }?.let { log.warn("request log full: {} entries dropped", it) }
        do {
            val items = ArrayList<RequestLog>(batch)
            if (queue.drainTo(items, batch) > 0) store.insert(items)
        } while (items.size == batch)
    }

    suspend fun prune(before: Instant) = store.prune(before)
}
