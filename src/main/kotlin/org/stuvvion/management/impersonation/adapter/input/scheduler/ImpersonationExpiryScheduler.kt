package org.stuvvion.management.impersonation.adapter.input.scheduler

import org.springframework.scheduling.annotation.Scheduled
import org.stuvvion.management.shared.application.DistributedLock
import org.stuvvion.management.impersonation.application.port.input.ExpireImpersonations

class ImpersonationExpiryScheduler(private val useCase: ExpireImpersonations, private val lock: DistributedLock) {
    @Scheduled(fixedDelayString = "\${management.impersonation.expiry-interval:PT1M}")
    suspend fun run() {
        // Alta disponibilidad: con varias réplicas, una sola ejecuta este ciclo.
        lock.runExclusive("impersonation-expiry", 120) { useCase.expire() }
    }
}
