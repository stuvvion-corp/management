package org.stuvvion.management.payments.api.model

import java.util.UUID

data class CheckoutSession(val paymentId: UUID, val provider: String, val checkoutUrl: String)
