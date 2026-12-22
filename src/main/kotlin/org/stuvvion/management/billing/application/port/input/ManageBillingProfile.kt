package org.stuvvion.management.billing.application.port.input

import java.util.UUID
import org.stuvvion.management.billing.domain.model.BillingCaller
import org.stuvvion.management.billing.domain.model.BillingProfile
import org.stuvvion.management.billing.domain.model.TaxBuyer
import org.stuvvion.management.shared.domain.model.Actor

interface ManageBillingProfile {
    /** true si no se puede pagar sin datos fiscales. */
    val required: Boolean
    suspend fun find(caller: BillingCaller, organizationId: UUID): BillingProfile?
    suspend fun save(caller: BillingCaller, organizationId: UUID, buyer: TaxBuyer, actor: Actor, correlationId: String?): BillingProfile
}
