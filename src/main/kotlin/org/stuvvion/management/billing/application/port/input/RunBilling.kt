package org.stuvvion.management.billing.application.port.input

import org.stuvvion.management.billing.application.result.RunResult
import org.stuvvion.management.shared.domain.model.Actor

interface RunBilling {
    /**
     * [advance] = factura anticipada del período en curso: solo cuota recurrente del plan (sin consumo ni cierre de uso) y exige [organizationId].
     */
    suspend fun run(period: String, actor: Actor, correlationId: String?, organizationId: java.util.UUID? = null, advance: Boolean = false): RunResult
}
