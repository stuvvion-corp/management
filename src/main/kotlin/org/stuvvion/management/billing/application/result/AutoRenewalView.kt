package org.stuvvion.management.billing.application.result

import java.time.Instant
import org.stuvvion.management.billing.domain.model.AutoRenewalStatus

data class AutoRenewalView(
    val status: AutoRenewalStatus,
    val amountMinor: Long,
    val currency: String,
    val period: String,
    val nextChargeAt: Instant?,
    val cardBrand: String?,
    val cardLast4: String?,
    val cardExpiry: String?,
    val reason: String?,
)
