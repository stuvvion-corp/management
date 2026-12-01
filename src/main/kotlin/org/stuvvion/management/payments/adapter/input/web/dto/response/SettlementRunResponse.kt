package org.stuvvion.management.payments.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class SettlementRunResponse(
    val id: UUID, val provider: String, val periodFrom: Instant, val periodTo: Instant, val uploadedBy: String, val uploadedAt: Instant,
    val linesCount: Int, val matchedCount: Int, val clean: Boolean, val findings: List<SettlementFindingResponse>,
)
