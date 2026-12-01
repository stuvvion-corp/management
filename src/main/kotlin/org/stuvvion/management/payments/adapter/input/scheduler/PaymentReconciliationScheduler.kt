package org.stuvvion.management.payments.adapter.input.scheduler

import org.springframework.scheduling.annotation.Scheduled
import org.stuvvion.management.shared.application.DistributedLock
import org.stuvvion.management.payments.application.port.input.ReconcilePayments

class PaymentReconciliationScheduler(private val useCase: ReconcilePayments, private val lock: DistributedLock) {
    @Scheduled(fixedDelayString = "\${management.payments.reconcile-interval:PT10M}", initialDelayString = "PT2M")
    suspend fun run() {
        // Alta disponibilidad: con varias réplicas, una sola ejecuta este ciclo.
        lock.runExclusive("payments-reconcile", 900) { useCase.reconcile() }
    }
}
