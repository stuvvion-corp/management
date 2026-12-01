package org.stuvvion.management.entitlements.application.result

import org.stuvvion.management.entitlements.application.query.SubscriptionCursor
import org.stuvvion.management.entitlements.domain.model.Subscription

data class SubscriptionPage(
    val items: List<Subscription>,
    val next: SubscriptionCursor?
)