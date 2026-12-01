package org.stuvvion.management.payments.application.result

import org.stuvvion.management.payments.application.query.PaymentCursor
import org.stuvvion.management.payments.domain.model.Payment

data class PaymentPage(val items: List<Payment>, val next: PaymentCursor?)
