package org.stuvvion.management.entitlements.domain.model

enum class SubscriptionStatus {
    TRIAL,
    ACTIVE,
    PAST_DUE,
    SUSPENDED,
    CANCELED;

    val isLive: Boolean get() = this != CANCELED

    val isOperable: Boolean get() = this == TRIAL || this == ACTIVE || this == PAST_DUE
}