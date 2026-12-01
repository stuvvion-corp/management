package org.stuvvion.management.notifications.adapter.input.scheduler

import org.springframework.scheduling.annotation.Scheduled
import org.stuvvion.management.shared.application.DistributedLock
import org.stuvvion.management.notifications.application.port.input.DispatchNotifications

class NotificationDispatchScheduler(private val useCase: DispatchNotifications, private val lock: DistributedLock) {
    @Scheduled(fixedDelayString = "\${management.push.dispatch-interval:PT5S}", initialDelayString = "PT15S")
    suspend fun run() {
        // Alta disponibilidad: con varias réplicas, una sola ejecuta este ciclo.
        lock.runExclusive("notifications-dispatch", 120) { useCase.dispatch() }
    }
}
