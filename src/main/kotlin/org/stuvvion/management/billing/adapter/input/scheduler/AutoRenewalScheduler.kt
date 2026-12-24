package org.stuvvion.management.billing.adapter.input.scheduler

import org.springframework.scheduling.annotation.Scheduled
import org.stuvvion.management.billing.application.port.input.ProcessAutoRenewals
import org.stuvvion.management.shared.application.DistributedLock

class AutoRenewalScheduler(private val useCase: ProcessAutoRenewals, private val lock: DistributedLock) {
    @Scheduled(fixedDelayString = "\${management.billing.auto-renewal.interval:PT15M}", initialDelayString = "PT3M")
    suspend fun run() {
        // Arrendamiento mayor que un lote completo agotando el tiempo de espera del proveedor (50 × 15 s).
        lock.runExclusive("billing-auto-renewal", 1200) { useCase.sendNotices(); useCase.chargeDue() }
    }
}
