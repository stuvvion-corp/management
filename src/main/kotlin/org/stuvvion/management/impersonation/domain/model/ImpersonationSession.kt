package org.stuvvion.management.impersonation.domain.model

import java.time.Duration
import java.time.Instant
import java.util.UUID
import org.stuvvion.management.shared.domain.exception.InvalidInputException

data class ImpersonationSession(
    val id: UUID,
    val actorId: String,
    val targetUserId: String,
    val organizationId: UUID,
    val appKey: String,
    val reason: String,
    val status: ImpersonationStatus,
    val tokenHash: String,
    val deviceInfo: String?,
    val approvalId: UUID?,
    val startedAt: Instant,
    val expiresAt: Instant,
    val endedAt: Instant?,
    val endedBy: String?,
) {
    fun isUsable(now: Instant): Boolean = status == ImpersonationStatus.ACTIVE && now.isBefore(expiresAt)

    fun end(by: String, now: Instant): ImpersonationSession =
        copy(status = if (by == actorId) ImpersonationStatus.ENDED else ImpersonationStatus.REVOKED, endedAt = now, endedBy = by)

    companion object {
        private val APP_KEY = Regex("^[a-z][a-z0-9-]{1,39}$")

        fun start(
            id: UUID, actorId: String, targetUserId: String, organizationId: UUID, appKey: String, reason: String,
            minutes: Long?, tokenHash: String, deviceInfo: String?, approvalId: UUID?, now: Instant,
        ): ImpersonationSession {
            val r = reason.trim()
            if (r.length !in ImpersonationRules.MIN_REASON..ImpersonationRules.MAX_REASON) throw InvalidInputException("reason must have 10-500 characters")
            val m = minutes ?: ImpersonationRules.DEFAULT_MINUTES
            if (m !in 1..ImpersonationRules.MAX_MINUTES) throw InvalidInputException("duration must be between 1 and 30 minutes")
            if (!APP_KEY.matches(appKey)) throw InvalidInputException("invalid app key")
            if (targetUserId.isBlank() || targetUserId.length > 200) throw InvalidInputException("invalid target user")
            return ImpersonationSession(
                id, actorId, targetUserId.trim(), organizationId, appKey, r, ImpersonationStatus.ACTIVE, tokenHash,
                deviceInfo?.take(200), approvalId, now, now.plus(Duration.ofMinutes(m)), null, null,
            )
        }
    }
}
