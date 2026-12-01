package org.stuvvion.management.payments.adapter.input.web.dto.response

data class PaymentPageResponse(val items: List<PaymentResponse>, val nextCursor: String?)
