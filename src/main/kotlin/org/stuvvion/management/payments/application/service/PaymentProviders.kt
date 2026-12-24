package org.stuvvion.management.payments.application.service

import org.stuvvion.management.payments.application.port.output.CheckoutGateway
import org.stuvvion.management.payments.application.port.output.PaymentStatusGateway
import org.stuvvion.management.payments.application.port.output.RefundGateway
import org.stuvvion.management.payments.application.port.output.WebhookParser
import org.stuvvion.management.payments.domain.model.PaymentProvider

/** Proveedores habilitados y sus adaptadores. Vacío cuando management.payments.enabled=false. */
data class PaymentProviders(
    val checkout: List<CheckoutGateway>,
    val parsers: List<WebhookParser>,
    val refunds: List<RefundGateway>,
    val status: List<PaymentStatusGateway>,
    val defaultProvider: PaymentProvider?,
    val cardCharge: List<org.stuvvion.management.payments.application.port.output.CardChargeGateway> = emptyList(),
    val embedded: List<org.stuvvion.management.payments.application.port.output.EmbeddedCheckoutGateway> = emptyList(),
)
