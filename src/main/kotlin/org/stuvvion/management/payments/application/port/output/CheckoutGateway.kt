package org.stuvvion.management.payments.application.port.output

import java.time.Instant
import org.stuvvion.management.payments.application.result.ProviderCheckout
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider

/** Crea la página de pago alojada por el proveedor. Una implementación por proveedor. */
interface CheckoutGateway {
    val provider: PaymentProvider

    /** @throws org.stuvvion.management.shared.domain.exception.PaymentProviderException si el proveedor no responde o rechaza. */
    suspend fun createCheckout(payment: Payment, successUrl: String, cancelUrl: String, payerEmail: String?, expiresAt: Instant): ProviderCheckout
}
