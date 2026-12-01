package org.stuvvion.management.billing.adapter.input.web.dto.response

import java.util.UUID

data class InvoiceCheckoutResponse(val paymentId: UUID, val provider: String, val checkoutUrl: String)
