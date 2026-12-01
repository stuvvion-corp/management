package org.stuvvion.management.integrations.adapter.output.access

import org.stuvvion.management.payments.api.PaymentsApi
import org.stuvvion.management.payments.api.model.CheckoutRequest
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.integrations.application.port.output.PaymentAuthorizer
import org.stuvvion.management.integrations.domain.model.IntegrationInstall
import org.stuvvion.management.integrations.domain.model.PaymentDecision

/**
 * Cobra la activación en línea: devuelve Pending con el enlace de pago; la activación ocurre al liquidarse el cobro
 * ([org.stuvvion.management.integrations.application.service.IntegrationPaymentSettlement]). Importe = cuota de activación; si es 0,
 * la primera cuota recurrente (el mes de activación no se vuelve a facturar, ver IntegrationBilling).
 */
class PaymentsApiAuthorizer(private val payments: PaymentsApi) : PaymentAuthorizer {
    override suspend fun authorize(install: IntegrationInstall): PaymentDecision {
        val terms = install.termsSnapshot
        val amount = if (terms.activationFeeMinor > 0) terms.activationFeeMinor else terms.recurringFeeMinor
        val session = payments.startCheckout(
            CheckoutRequest(PaymentPurpose.INTEGRATION_INSTALL, install.id, install.organizationId, amount, terms.currency, "STUVVION integration (${install.appKey})"),
        )
        return PaymentDecision.Pending(session.paymentId.toString(), session.checkoutUrl)
    }
}
