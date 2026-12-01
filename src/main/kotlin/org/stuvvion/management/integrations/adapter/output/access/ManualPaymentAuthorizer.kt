package org.stuvvion.management.integrations.adapter.output.access

import org.stuvvion.management.integrations.application.port.output.PaymentAuthorizer
import org.stuvvion.management.integrations.domain.model.IntegrationInstall
import org.stuvvion.management.integrations.domain.model.PaymentDecision

/** No cobra: deja la instalación en PENDING_PAYMENT hasta que facturación confirme manualmente (`confirm-payment`). */
class ManualPaymentAuthorizer : PaymentAuthorizer {
    override suspend fun authorize(install: IntegrationInstall): PaymentDecision = PaymentDecision.Pending(null)
}
