package org.stuvvion.management.payments.api

import org.stuvvion.management.payments.api.model.PaymentSettlement

/**
 * Lo implementa cada contexto que cobra (integraciones, facturación). Se invoca AL MENOS una vez por cobro liquidado:
 * la implementación debe ser idempotente.
 */
interface PaymentSettlementListener {
    suspend fun onSettled(settlement: PaymentSettlement)
}
