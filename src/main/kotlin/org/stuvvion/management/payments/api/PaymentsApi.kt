package org.stuvvion.management.payments.api

import org.stuvvion.management.payments.api.model.CheckoutRequest
import org.stuvvion.management.payments.api.model.CheckoutSession

/** Contrato para que otros contextos inicien un cobro en línea (Stripe/Nuvei) sin conocer al proveedor. */
interface PaymentsApi {
    /** Idempotente por (purpose, referenceId): si ya hay un cobro abierto igual, devuelve el mismo enlace. */
    suspend fun startCheckout(request: CheckoutRequest): CheckoutSession
}
