package org.stuvvion.management.billing.application.result

data class RunResult(
    val period: String,
    val created: Int,
    val skippedExisting: Int,
    val skippedEmpty: Int
)
