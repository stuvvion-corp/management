package org.stuvvion.management.observability.adapter.input.scheduler

import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.scheduling.annotation.Scheduled
import org.stuvvion.management.observability.application.service.RequestLogBuffer
import org.stuvvion.management.shared.application.DistributedLock

/** Guarda la cola de registros (cada réplica la suya) y borra los que superan la retención (una sola). */
class RequestLogScheduler(private val buffer: RequestLogBuffer, private val lock: DistributedLock, private val retention: Duration, private val clock: Clock) : DisposableBean {
    private val log = LoggerFactory.getLogger(RequestLogScheduler::class.java)

    @Scheduled(fixedDelayString = "\${management.observability.flush-interval:PT2S}")
    suspend fun flush() = quietly("flush") { buffer.flush() }

    @Scheduled(fixedDelayString = "PT6H", initialDelayString = "PT1M")
    suspend fun prune() = quietly("prune") { lock.runExclusive("request-log-prune", 600) { buffer.prune(clock.instant().minus(retention)) } }

    /** Lo pendiente al apagar no se pierde en cada despliegue. */
    override fun destroy() = runBlocking { flush() }

    private suspend fun quietly(what: String, task: suspend () -> Unit) {
        try { task() } catch (e: CancellationException) { throw e } catch (e: Exception) { log.warn("request log {} failed cause={}", what, e.javaClass.simpleName) }
    }
}
