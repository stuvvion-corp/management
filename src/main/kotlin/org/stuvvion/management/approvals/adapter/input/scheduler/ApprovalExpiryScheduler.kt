package org.stuvvion.management.approvals.adapter.input.scheduler

import org.springframework.scheduling.annotation.Scheduled
import org.stuvvion.management.shared.application.DistributedLock
import org.stuvvion.management.approvals.application.port.input.ExpireApprovals

class ApprovalExpiryScheduler(private val useCase: ExpireApprovals, private val lock: DistributedLock) {
    @Scheduled(fixedDelayString = "\${management.approvals.expiry-interval:PT1M}")
    suspend fun run() {
        // Alta disponibilidad: con varias réplicas, una sola ejecuta este ciclo.
        lock.runExclusive("approvals-expiry", 120) { useCase.expire() }
    }
}
