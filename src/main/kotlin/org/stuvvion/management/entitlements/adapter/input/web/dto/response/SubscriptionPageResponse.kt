package org.stuvvion.management.entitlements.adapter.input.web.dto.response

data class SubscriptionPageResponse(
    val items: List<SubscriptionResponse>,
    val nextCursor: String?
)