package org.stuvvion.management.payments.domain.service

import java.util.UUID

object ReturnUrl {
    /** Agrega ?payment_id= (o &payment_id=) a la URL de retorno configurada. */
    fun withPayment(base: String, paymentId: UUID): String = base + (if (base.contains('?')) "&" else "?") + "payment_id=" + paymentId
}
