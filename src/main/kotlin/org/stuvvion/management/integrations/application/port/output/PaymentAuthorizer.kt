package org.stuvvion.management.integrations.application.port.output

import org.stuvvion.management.integrations.domain.model.IntegrationInstall
import org.stuvvion.management.integrations.domain.model.PaymentDecision

/** Autorización comercial. Hoy solo existe el adaptador manual; un proveedor real (Stripe, Datafast…) implementa este puerto. */
interface PaymentAuthorizer {
    suspend fun authorize(install: IntegrationInstall): PaymentDecision
}
