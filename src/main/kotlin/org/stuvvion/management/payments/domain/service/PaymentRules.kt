package org.stuvvion.management.payments.domain.service

import org.stuvvion.management.payments.api.model.CheckoutRequest
import org.stuvvion.management.shared.domain.exception.InvalidInputException

object PaymentRules {
    private val CURRENCY = Regex("^[A-Z]{3}$")
    private const val MAX_AMOUNT_MINOR = 100_000_000_000L

    fun requireValid(request: CheckoutRequest) {
        if (request.amountMinor <= 0 || request.amountMinor > MAX_AMOUNT_MINOR) throw InvalidInputException("amount must be positive")
        if (!CURRENCY.matches(request.currency)) throw InvalidInputException("currency must be ISO 4217 uppercase")
        if (request.description.isBlank() || request.description.length > 200) throw InvalidInputException("description is required (max 200)")
        if (request.payerEmail != null && (request.payerEmail.length > 254 || !request.payerEmail.contains('@'))) throw InvalidInputException("invalid payer email")
    }
}
