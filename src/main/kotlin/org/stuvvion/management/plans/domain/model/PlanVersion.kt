package org.stuvvion.management.plans.domain.model

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.shared.domain.exception.ConflictException

data class PlanVersion(
    val id: UUID,
    val planId: UUID,
    val number: Int,
    val status: PlanVersionStatus,
    val price: Price,
    val grants: List<EntitlementGrant>,
    val createdBy: String,
    val createdAt: Instant,
    val modifiedBy: String,
    val updatedAt: Instant,
    val approvedBy: String?,
    val approvedAt: Instant?,
    val publishedAt: Instant?,
    val retiredAt: Instant?,
    val version: Long,
) {
    fun requireDraft() {
        if (status != PlanVersionStatus.DRAFT) throw ConflictException("plan version is not a draft")
    }

    fun withDraftContent(price: Price, grants: List<EntitlementGrant>, by: String, now: Instant): PlanVersion {
        requireDraft()
        return copy(price = price, grants = grants, modifiedBy = by, updatedAt = now)
    }

    fun published(approver: String, requireDistinctApprover: Boolean, now: Instant): PlanVersion {
        requireDraft()
        if (requireDistinctApprover && (approver == createdBy || approver == modifiedBy)) {
            throw ConflictException("the approver must differ from the author of the draft")
        }
        return copy(
            status = PlanVersionStatus.PUBLISHED,
            approvedBy = approver, approvedAt = now, publishedAt = now,
            modifiedBy = approver, updatedAt = now,
        )
    }

    fun retired(by: String, now: Instant): PlanVersion {
        if (status != PlanVersionStatus.PUBLISHED) throw ConflictException("only a published version can be retired")
        return copy(status = PlanVersionStatus.RETIRED, retiredAt = now, modifiedBy = by, updatedAt = now)
    }

    companion object {
        fun draft(
            id: UUID,
            planId: UUID,
            number: Int,
            price: Price,
            grants: List<EntitlementGrant>,
            by: String,
            now: Instant,
        ): PlanVersion = PlanVersion(
            id, planId, number, PlanVersionStatus.DRAFT, price, grants,
            by, now, by, now, null, null, null, null, 0,
        )
    }
}