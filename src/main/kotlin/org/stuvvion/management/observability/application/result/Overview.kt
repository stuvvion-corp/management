package org.stuvvion.management.observability.application.result

import java.time.Instant
import org.stuvvion.management.observability.domain.model.ApiHealth
import org.stuvvion.management.observability.domain.model.Attention
import org.stuvvion.management.observability.domain.model.PaymentTotals
import org.stuvvion.management.observability.domain.model.Period
import org.stuvvion.management.observability.domain.model.TaxDocumentTotals

data class Overview(
    val period: Period, val from: Instant, val attention: Attention, val payments: PaymentTotals, val previousPayments: PaymentTotals,
    val taxDocuments: TaxDocumentTotals, val api: ApiHealth,
)
