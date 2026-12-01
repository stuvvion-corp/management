package org.stuvvion.management.notifications.domain.model

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.shared.domain.exception.InvalidInputException

data class PushDevice(
    val id: UUID,
    val userId: String,
    val platform: DevicePlatform,
    val token: String,
    val label: String?,
    val minSeverity: Int,
    val enabled: Boolean,
    val createdAt: Instant,
    val updatedAt: Instant,
    val lastSeenAt: Instant,
) {
    companion object {
        fun register(id: UUID, userId: String, platform: DevicePlatform, token: String, label: String?, minSeverity: Int?, now: Instant): PushDevice {
            val t = token.trim()
            if (t.length !in NotificationRules.MIN_TOKEN..NotificationRules.MAX_TOKEN) throw InvalidInputException("invalid device token")
            val sev = minSeverity ?: NotificationRules.DEFAULT_MIN_SEVERITY
            if (sev !in 1..4) throw InvalidInputException("minSeverity must be between 1 and 4")
            return PushDevice(id, userId, platform, t, label?.trim()?.take(80)?.takeIf { it.isNotEmpty() }, sev, true, now, now, now)
        }
    }
}
