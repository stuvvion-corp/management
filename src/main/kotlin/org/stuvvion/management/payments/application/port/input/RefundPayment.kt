package org.stuvvion.management.payments.application.port.input

import org.stuvvion.management.payments.application.command.RefundPaymentCommand
import org.stuvvion.management.payments.domain.model.Refund
import org.stuvvion.management.shared.domain.model.Actor

interface RefundPayment {
    /** Idempotente por (pago, requestKey). Exige aprobación previa (cuatro ojos) solo al crear el reembolso. */
    suspend fun refund(command: RefundPaymentCommand, actor: Actor, correlationId: String?): Refund
}
