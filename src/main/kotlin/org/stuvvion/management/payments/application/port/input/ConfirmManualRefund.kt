package org.stuvvion.management.payments.application.port.input

import java.util.UUID
import org.stuvvion.management.payments.domain.model.Refund
import org.stuvvion.management.shared.domain.model.Actor

interface ConfirmManualRefund {
    /** Confirma un reembolso MANUAL_REQUIRED ya hecho en el portal del proveedor, con su referencia. */
    suspend fun confirm(refundId: UUID, reference: String, actor: Actor, correlationId: String?): Refund
}
