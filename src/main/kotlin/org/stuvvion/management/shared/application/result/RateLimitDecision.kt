package org.stuvvion.management.shared.application.result

data class RateLimitDecision(
    val allowed: Boolean,
    val remaining: Int,
    val retryAfterSeconds: Long
)