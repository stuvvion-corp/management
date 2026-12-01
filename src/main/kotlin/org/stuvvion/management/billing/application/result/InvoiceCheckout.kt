package org.stuvvion.management.billing.application.result

import java.util.UUID

data class InvoiceCheckout(val paymentId: UUID, val provider: String, val checkoutUrl: String)
