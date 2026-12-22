package org.stuvvion.management.billing.application.port.output

import java.util.UUID
import org.stuvvion.management.billing.domain.model.BillingProfile

interface BillingProfileRepository {
    suspend fun find(organizationId: UUID): BillingProfile?
    suspend fun save(profile: BillingProfile)
}
