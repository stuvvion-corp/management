package org.stuvvion.management.adminauth.adapter.input.scheduler

import org.springframework.scheduling.annotation.Scheduled
import org.stuvvion.management.shared.application.DistributedLock
import org.stuvvion.management.adminauth.application.port.input.PurgeExpiredAuthData

class AuthRetentionScheduler(private val useCase: PurgeExpiredAuthData, private val lock: DistributedLock) {
    @Scheduled(cron = "\${management.adminauth.retention.cron:0 30 3 * * *}", zone = "UTC")
    suspend fun run() {
        lock.runExclusive("adminauth-retention", 600) { useCase.purge() }
    }
}
