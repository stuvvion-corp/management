package org.stuvvion.management.billing.application.result

import java.time.Instant
import java.util.UUID

data class IssuedInvoice(
    val id: UUID, val accessKey: String?, val outcome: Outcome, val authorizationNumber: String?, val authorizedAt: Instant?, val error: String?,
) {
    enum class Outcome { IN_PROGRESS, AUTHORIZED, REJECTED }
}
