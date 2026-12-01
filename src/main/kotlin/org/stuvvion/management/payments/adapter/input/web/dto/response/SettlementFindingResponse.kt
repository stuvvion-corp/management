package org.stuvvion.management.payments.adapter.input.web.dto.response

import java.util.UUID

data class SettlementFindingResponse(val kind: String, val providerReference: String?, val paymentId: UUID?, val expectedMinor: Long?, val actualMinor: Long?, val currency: String?)
