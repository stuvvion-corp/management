package org.stuvvion.management.plans.domain.model

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.shared.domain.exception.InvalidInputException

data class Plan(
    val id: UUID,
    val appKey: String,
    val key: PlanKey,
    val name: String,
    val visibility: PlanVisibility,
    val organizationId: UUID?,
    val createdBy: String,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    init {
        when (visibility) {
            PlanVisibility.PUBLIC -> if (organizationId != null) throw InvalidInputException("a public plan has no organization")
            PlanVisibility.PRIVATE -> if (organizationId == null) throw InvalidInputException("a private plan needs an organization")
        }
    }

    companion object {
        fun create(
            id: UUID,
            appKey: String,
            key: PlanKey,
            name: String,
            visibility: PlanVisibility,
            organizationId: UUID?,
            createdBy: String,
            now: Instant,
        ): Plan = Plan(id, AppKey.require(appKey), key, normalizeName(name), visibility, organizationId, createdBy, now, now)

        private fun normalizeName(raw: String): String {
            val name = raw.trim()
            if (name.isEmpty() || name.length > 200 || name.any { it.isISOControl() }) {
                throw InvalidInputException("name must be 1-200 characters without control characters")
            }
            return name
        }
    }
}