package org.stuvvion.management.payments.application.port.output

import org.stuvvion.management.payments.domain.model.Payment

/** Comprobante de pago al cliente (detalle, id de transacción y código de autorización). */
interface PaymentReceiptSender {
    /** true si el correo se entregó al proveedor de correo. Nunca debe lanzar por datos del cobro; los fallos de envío pueden lanzar. */
    suspend fun send(payment: Payment): Boolean
}
