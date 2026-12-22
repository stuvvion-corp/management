package org.stuvvion.management.billing.application.result

import java.time.LocalDate
import org.stuvvion.management.billing.domain.model.TaxBreakdown
import org.stuvvion.management.billing.domain.model.TaxBuyer

data class EmissionRequest(
    val idempotencyKey: String, val issueDate: LocalDate, val buyer: TaxBuyer, val code: String, val description: String,
    val amount: TaxBreakdown, val paymentMethod: String, val additionalInfo: Map<String, String>,
)
