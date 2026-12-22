package org.stuvvion.management.payments.api

import java.util.UUID
import org.stuvvion.management.payments.api.model.PaymentPurpose

/** Se invoca cuando un reembolso queda SUCCEEDED. [fullyRefunded]: el total reembolsado cubre el pago. Debe ser idempotente. */
interface RefundSettlementListener {
    suspend fun onRefunded(paymentId: UUID, purpose: PaymentPurpose, referenceId: UUID, organizationId: UUID, fullyRefunded: Boolean)
}
