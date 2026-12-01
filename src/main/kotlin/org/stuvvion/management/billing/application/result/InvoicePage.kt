package org.stuvvion.management.billing.application.result

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.billing.domain.model.Invoice

data class InvoicePage(
    val items: List<Invoice>,
    val nextCursor: Pair<Instant, UUID>?
)
