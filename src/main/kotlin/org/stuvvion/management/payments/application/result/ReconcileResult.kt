package org.stuvvion.management.payments.application.result

/** unsupported = cobros pendientes de un proveedor sin consulta automática (Nuvei): revisar a mano en su portal. */
data class ReconcileResult(val checked: Int, val settled: Int, val expired: Int, val refundsUpdated: Int, val unsupported: Int)
