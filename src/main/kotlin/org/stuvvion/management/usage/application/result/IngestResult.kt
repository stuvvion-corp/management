package org.stuvvion.management.usage.application.result

data class IngestResult(
    val accepted: Int,
    val duplicates: Int,
    val rejected: List<RejectedEvent>
)