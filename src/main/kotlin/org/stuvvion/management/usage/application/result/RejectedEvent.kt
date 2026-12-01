package org.stuvvion.management.usage.application.result

import org.stuvvion.management.usage.domain.model.RejectionCode

data class RejectedEvent(
    val index: Int,
    val eventId: String?,
    val code: RejectionCode
)