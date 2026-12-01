package org.stuvvion.management.payments.domain.model

import java.time.Instant
import java.util.UUID

data class SettlementRun(
    val id: UUID, val provider: PaymentProvider, val periodFrom: Instant, val periodTo: Instant, val uploadedBy: String, val uploadedAt: Instant,
    val linesCount: Int, val matchedCount: Int, val findings: List<SettlementFinding>,
) {
    val clean: Boolean get() = findings.isEmpty()
}
