package org.stuvvion.management.entitlements.domain.model

enum class SubscriptionEventType {
    ASSIGNED,
    PLAN_CHANGED,
    PLAN_CHANGE_SCHEDULED,
    CANCEL_SCHEDULED,
    CANCELED,
    SUSPENDED,
    REACTIVATED,
    RENEWED
}