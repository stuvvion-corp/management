package org.stuvvion.management.payments.application.port.input

import org.stuvvion.management.payments.application.result.ReconcileResult

interface ReconcilePayments {
    /** Consulta al proveedor los cobros y reembolsos que llevan demasiado tiempo pendientes y aplica lo que ya se resolvió. */
    suspend fun reconcile(): ReconcileResult
}
