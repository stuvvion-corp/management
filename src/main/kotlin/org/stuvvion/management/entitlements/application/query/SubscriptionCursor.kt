package org.stuvvion.management.entitlements.application.query

import java.time.Instant
import java.util.UUID

data class SubscriptionCursor(
    val createdAt: Instant,
    val id: UUID
)