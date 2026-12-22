package org.stuvvion.management.billing.adapter.input.scheduler

import org.springframework.scheduling.annotation.Scheduled
import org.stuvvion.management.billing.application.port.input.ProcessTaxDocuments
import org.stuvvion.management.shared.application.DistributedLock

class TaxDocumentScheduler(private val useCase: ProcessTaxDocuments, private val lock: DistributedLock) {
    @Scheduled(fixedDelayString = "\${management.billing.einvoicing.interval:PT30S}", initialDelayString = "PT30S")
    suspend fun run() {
        // Arrendamiento mayor que un lote completo agotando el tiempo de espera (50 × 20 s).
        lock.runExclusive("billing-tax-documents", 1200) { useCase.processDue() }
    }
}
