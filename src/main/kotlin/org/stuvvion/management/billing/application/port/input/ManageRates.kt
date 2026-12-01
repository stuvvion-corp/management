package org.stuvvion.management.billing.application.port.input

import java.util.UUID
import org.stuvvion.management.billing.domain.model.Rate
import org.stuvvion.management.shared.domain.model.Actor

interface ManageRates {
    suspend fun upsert(planVersionId: UUID, metric: String, currency: String, priceMinor: Long, perUnits: Long, actor: Actor, correlationId: String?): Rate
}
