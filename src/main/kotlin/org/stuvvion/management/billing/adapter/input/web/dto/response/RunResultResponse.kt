package org.stuvvion.management.billing.adapter.input.web.dto.response

data class RunResultResponse(
    val period: String,
    val created: Int,
    val skippedExisting: Int,
    val skippedEmpty: Int
)
