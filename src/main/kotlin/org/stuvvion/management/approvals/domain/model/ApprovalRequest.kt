package org.stuvvion.management.approvals.domain.model

import java.time.Duration
import java.time.Instant
import java.util.UUID
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.ForbiddenOperationException
import org.stuvvion.management.shared.domain.exception.InvalidInputException

data class ApprovalRequest(
    val id: UUID,
    val action: String,
    val targetType: String,
    val targetId: String,
    val organizationId: UUID?,
    val requestedBy: String,
    val reason: String,
    val status: ApprovalStatus,
    val decidedBy: String?,
    val decidedAt: Instant?,
    val decisionNote: String?,
    val expiresAt: Instant,
    val consumedAt: Instant?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val version: Long,
) {
    fun isExpired(now: Instant): Boolean = !now.isBefore(expiresAt)

    /** Aprobar o rechazar: solo PENDING, no vencida y NUNCA por quien la solicitó. */
    fun decide(approve: Boolean, by: String, note: String?, now: Instant): ApprovalRequest {
        if (status != ApprovalStatus.PENDING) throw ConflictException("approval is not pending")
        if (isExpired(now)) throw ConflictException("approval expired")
        if (by == requestedBy) throw ForbiddenOperationException("requester cannot decide their own request")
        return copy(
            status = if (approve) ApprovalStatus.APPROVED else ApprovalStatus.REJECTED,
            decidedBy = by, decidedAt = now, decisionNote = note?.trim()?.takeIf { it.isNotEmpty() }, updatedAt = now,
        )
    }

    /** Super admin shortcut: the requester is also the decider. Still single-use and bound to (action, target, requester). */
    fun selfApproved(now: Instant): ApprovalRequest =
        copy(status = ApprovalStatus.APPROVED, decidedBy = requestedBy, decidedAt = now, decisionNote = "self-approved by super admin", updatedAt = now)

    fun cancel(by: String, now: Instant): ApprovalRequest {
        if (status != ApprovalStatus.PENDING) throw ConflictException("approval is not pending")
        if (by != requestedBy) throw ForbiddenOperationException("only the requester can cancel")
        return copy(status = ApprovalStatus.CANCELED, updatedAt = now)
    }

    /** Uso único: una aprobación autoriza UNA ejecución de (acción, objetivo, solicitante). */
    fun consume(action: String, targetType: String, targetId: String, requester: String, now: Instant): ApprovalRequest {
        val valid = status == ApprovalStatus.APPROVED && !isExpired(now) &&
            this.action == action && this.targetType == targetType && this.targetId == targetId && requestedBy == requester
        if (!valid) throw ConflictException("approval is not valid for this operation")
        return copy(status = ApprovalStatus.CONSUMED, consumedAt = now, updatedAt = now)
    }

    companion object {
        fun create(
            id: UUID, action: String, targetType: String, targetId: String, organizationId: UUID?,
            requestedBy: String, reason: String, ttl: Duration?, now: Instant,
        ): ApprovalRequest {
            val r = reason.trim()
            if (r.length !in ApprovalRules.MIN_REASON..ApprovalRules.MAX_REASON) throw InvalidInputException("reason must have 10-500 characters")
            val life = ttl ?: ApprovalRules.DEFAULT_TTL
            if (life.isNegative || life.isZero || life > ApprovalRules.MAX_TTL) throw InvalidInputException("ttl must be between 1 minute and 24 hours")
            return ApprovalRequest(
                id, action.trim(), targetType.trim(), targetId.trim(), organizationId, requestedBy, r, ApprovalStatus.PENDING,
                null, null, null, now.plus(life), null, now, now, 0,
            )
        }
    }
}
