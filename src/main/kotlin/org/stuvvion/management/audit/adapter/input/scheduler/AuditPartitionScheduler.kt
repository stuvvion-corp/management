package org.stuvvion.management.audit.adapter.input.scheduler

import jakarta.annotation.PreDestroy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.scheduling.annotation.Scheduled
import org.stuvvion.management.audit.application.port.input.MaintainAuditPartitions

class AuditPartitionScheduler(
    private val useCase: MaintainAuditPartitions,
    private val monthsAhead: Int,
) {
    private val log = LoggerFactory.getLogger(AuditPartitionScheduler::class.java)

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO
    )

    private val maintenanceMutex = Mutex()

    /**
     * Executes the initial maintenance 30 seconds
     * after the application is ready.
     */
    @EventListener(ApplicationReadyEvent::class)
    fun onApplicationReady() {
        scope.launch {
            delay(30_000)
            maintain()
        }
    }

    /**
     * Executes daily according to the configured UTC cron.
     */
    @Scheduled(
        cron = "\${management.audit.partitions.cron:0 15 3 * * *}",
        zone = "UTC",
    )
    suspend fun run() {
        maintain()
    }

    /**
     * Shared maintenance execution.
     * Prevents overlapping executions.
     */
    private suspend fun maintain() {
        maintenanceMutex.withLock {
            try {
                val created = useCase.ensureUpcoming(monthsAhead)

                if (created > 0) {
                    log.info("audit partitions created={}", created)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.error(
                    "audit partition maintenance failed cause={}",
                    e.javaClass.simpleName,
                    e,
                )
            }
        }
    }

    /**
     * Cancels pending scheduler coroutines during shutdown.
     */
    @PreDestroy
    fun shutdown() {
        scope.cancel()
    }
}