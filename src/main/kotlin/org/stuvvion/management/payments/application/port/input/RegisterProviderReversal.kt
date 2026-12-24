package org.stuvvion.management.payments.application.port.input

import java.util.UUID
import org.stuvvion.management.shared.domain.model.Actor

/** El dinero se devolvió fuera de la plataforma (p. ej. en el panel del proveedor) y el proveedor lo avisa. */
fun interface RegisterProviderReversal {
    /** Confirma con el proveedor y registra el reembolso total. false: no hay nada que registrar. Idempotente. */
    suspend fun register(paymentId: UUID, providerReference: String?, actor: Actor): Boolean
}
