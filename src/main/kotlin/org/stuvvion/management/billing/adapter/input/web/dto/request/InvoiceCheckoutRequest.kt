package org.stuvvion.management.billing.adapter.input.web.dto.request

import jakarta.validation.constraints.Email
import jakarta.validation.constraints.Size

data class InvoiceCheckoutRequest(@field:Email @field:Size(max = 254) val payerEmail: String? = null)
