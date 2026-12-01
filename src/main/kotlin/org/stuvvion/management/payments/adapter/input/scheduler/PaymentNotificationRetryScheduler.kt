package org.stuvvion.management.payments.adapter.input.scheduler

import org.springframework.scheduling.annotation.Scheduled
import org.stuvvion.management.shared.application.DistributedLock
import org.stuvvion.management.payments.application.port.input.RetryNotifications

class PaymentNotificationRetryScheduler(private val useCase: RetryNotifications, private val lock: DistributedLock) {
    @Scheduled(fixedDelayString = "\${management.payments.retry-interval:PT1M}")
    suspend fun run() {
        // Alta disponibilidad: con varias réplicas, una sola ejecuta este ciclo.
        lock.runExclusive("payments-notify-retry", 300) { useCase.retry() }
    }
}
