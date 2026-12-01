package org.stuvvion.management.organizations.domain.model

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.shared.domain.exception.InvalidInputException

data class Organization(
    val id: UUID,
    val slug: Slug,
    val name: String,
    val status: OrganizationStatus,
    val createdAt: Instant,
    val updatedAt: Instant,
    val version: Long,
) {
    fun withStatus(target: OrganizationStatus, now: Instant): Organization =
        if (status == target) this else copy(status = target, updatedAt = now)

    companion object {
        fun create(id: UUID, slug: Slug, name: String, now: Instant): Organization =
            Organization(id, slug, normalizeName(name), OrganizationStatus.ACTIVE, now, now, 0)

        private fun normalizeName(raw: String): String {
            val name = raw.trim()
            if (name.isEmpty() || name.length > 200 || name.any { it.isISOControl() }) {
                throw InvalidInputException("name must be 1-200 characters without control characters")
            }
            return name
        }
    }
}