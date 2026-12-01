package org.stuvvion.management.billing.adapter.input.web.dto.response

import java.util.UUID

data class RateResponse(
    val id: UUID,
    val planVersionId: UUID,
    val metric: String,
    val currency: String,
    val priceMinor: Long,
    val perUnits: Long
)