package org.stuvvion.management.billing.application.port.input

import org.stuvvion.management.billing.application.result.RunResult
import org.stuvvion.management.shared.domain.model.Actor

interface RunBilling {
    suspend fun run(period: String, actor: Actor, correlationId: String?): RunResult
}
