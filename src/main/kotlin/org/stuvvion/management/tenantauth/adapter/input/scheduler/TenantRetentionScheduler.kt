package org.stuvvion.management.tenantauth.adapter.input.scheduler

import org.springframework.scheduling.annotation.Scheduled
import org.stuvvion.management.shared.application.DistributedLock
import org.stuvvion.management.tenantauth.application.port.input.PurgeExpiredTenantAuthData

class TenantRetentionScheduler(private val useCase: PurgeExpiredTenantAuthData, private val lock: DistributedLock) {
    @Scheduled(cron = "\${management.tenantauth.retention.cron:0 45 3 * * *}", zone = "UTC")
    suspend fun run() {
        lock.runExclusive("tenantauth-retention", 600) { useCase.purge() }
    }
}
