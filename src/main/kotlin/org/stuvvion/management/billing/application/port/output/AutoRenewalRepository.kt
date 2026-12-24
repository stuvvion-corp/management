package org.stuvvion.management.billing.application.port.output

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.billing.domain.model.AutoRenewal

interface AutoRenewalRepository {
    suspend fun find(subscriptionId: UUID): AutoRenewal?

    /** Inserta o reemplaza la de la suscripción si su versión sigue siendo [AutoRenewal.version]. Devuelve false si otro la cambió. */
    suspend fun save(renewal: AutoRenewal): Boolean

    /** Activas cuyo próximo intento ya venció. */
    suspend fun listDue(now: Instant, limit: Int): List<AutoRenewal>

    /** Activas que vencen entre [from] y [until] y de las que aún no se avisó. */
    suspend fun listToNotify(from: Instant, until: Instant, limit: Int): List<AutoRenewal>
}
