package org.stuvvion.management.usage.adapter.input.web.dto.response

data class RejectedEventResponse(
    val index: Int,
    val eventId: String?,
    val code: String
)