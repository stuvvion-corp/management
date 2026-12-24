package org.stuvvion.management.billing.application.port.input

import java.util.UUID
import org.stuvvion.management.billing.application.command.EnrollAutoRenewalCommand
import org.stuvvion.management.billing.application.result.AutoRenewalView
import org.stuvvion.management.billing.application.result.RenewalOffer
import org.stuvvion.management.payments.api.model.CardPaymentResult
import org.stuvvion.management.shared.domain.model.Actor

interface ManageAutoRenewal {
    /** Qué se cobraría en cada renovación. Falla si la factura no es la cuota de una suscripción que se renueva. */
    suspend fun offer(organizationId: UUID, invoiceId: UUID): RenewalOffer

    /** Registra la aceptación y paga la factura con la tarjeta, autenticando al titular con 3DS. La renovación se activa cuando ese cobro se aprueba. */
    suspend fun enroll(command: EnrollAutoRenewalCommand, actor: Actor, correlationId: String?): CardPaymentResult

    suspend fun find(organizationId: UUID, appKey: String): AutoRenewalView

    /** Deja de cobrar automáticamente y borra la tarjeta. No cancela la suscripción. */
    suspend fun cancel(organizationId: UUID, appKey: String, actor: Actor, correlationId: String?): AutoRenewalView
}
