package org.stuvvion.management.billing.domain.model

import java.time.Instant
import java.util.UUID

data class BillingProfile(val organizationId: UUID, val buyer: TaxBuyer, val updatedBy: String, val updatedAt: Instant)
