package org.stuvvion.management.payments.application.query

import java.time.Instant
import java.util.UUID

data class PaymentCursor(val createdAt: Instant, val id: UUID)
