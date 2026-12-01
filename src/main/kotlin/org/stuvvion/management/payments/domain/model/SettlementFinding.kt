package org.stuvvion.management.payments.domain.model

import java.util.UUID

data class SettlementFinding(
    val kind: SettlementFindingKind, val providerReference: String?, val paymentId: UUID?, val expectedMinor: Long?, val actualMinor: Long?, val currency: String?,
)
