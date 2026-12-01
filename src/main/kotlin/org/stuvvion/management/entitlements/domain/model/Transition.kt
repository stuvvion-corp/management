package org.stuvvion.management.entitlements.domain.model

data class Transition(
    val subscription: Subscription,
    val type: SubscriptionEventType,
    val reason: String? = null
)