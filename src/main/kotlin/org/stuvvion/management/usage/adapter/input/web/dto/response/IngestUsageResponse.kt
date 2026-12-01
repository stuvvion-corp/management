package org.stuvvion.management.usage.adapter.input.web.dto.response

data class IngestUsageResponse(
    val accepted: Int,
    val duplicates: Int,
    val rejected: List<RejectedEventResponse>
)