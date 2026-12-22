package org.stuvvion.management.billing.application.port.input

import java.util.UUID
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.shared.domain.model.Actor

/** Cobro de la primera cuota de una suscripción sin período de prueba (PENDING_PAYMENT). */
interface StartFirstPayment {
    /** Devuelve la factura EMITIDA de la primera cuota (la crea y emite si aún no existe). Idempotente. */
    suspend fun invoiceFor(organizationId: UUID, appKey: String, actor: Actor, correlationId: String?): Invoice
}
