package org.stuvvion.management.plans.domain.model

import org.stuvvion.management.shared.domain.exception.InvalidInputException

data class Price(
    val currency: String,
    val amountMinor: Long,
    val chargeType: ChargeType,
    val period: BillingPeriod?,
) {
    init {
        if (!CURRENCY.matches(currency)) throw InvalidInputException("currency must be an ISO-4217 code like USD")
        if (amountMinor < 0) throw InvalidInputException("amount must be >= 0")
        when (chargeType) {
            ChargeType.ONE_TIME -> if (period != null) throw InvalidInputException("a one-time charge has no billing period")
            ChargeType.RECURRING, ChargeType.USAGE ->
                if (period == null) throw InvalidInputException("a recurring or usage charge needs a billing period")
        }
    }

    private companion object {
        val CURRENCY = Regex("^[A-Z]{3}$")
    }
}