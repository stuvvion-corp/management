package org.stuvvion.management.incidents.domain.model

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.incidents.domain.service.IncidentWorkflow
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException

data class Incident(
    val id: UUID,
    val title: String,
    val description: String?,
    val severity: Severity,
    val status: IncidentStatus,
    val appKey: String?,
    val organizationId: UUID?,
    val source: IncidentSource,
    val fingerprint: String?,
    val assignedTo: String?,
    val createdBy: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    val acknowledgedAt: Instant?,
    val resolvedAt: Instant?,
    val version: Long,
) {
    fun transition(to: IncidentStatus, now: Instant): Incident {
        if (!IncidentWorkflow.canTransition(status, to)) throw ConflictException("transition $status -> $to is not allowed")
        return copy(
            status = to, updatedAt = now,
            acknowledgedAt = acknowledgedAt ?: if (to == IncidentStatus.ACK) now else null,
            resolvedAt = if (to == IncidentStatus.RESOLVED) now else if (to == IncidentStatus.INVESTIGATING) null else resolvedAt,
        )
    }

    fun assign(assignee: String, now: Instant): Incident {
        if (status == IncidentStatus.CLOSED) throw ConflictException("incident is closed")
        val a = assignee.trim()
        if (a.isEmpty() || a.length > 200) throw InvalidInputException("invalid assignee")
        return copy(assignedTo = a, updatedAt = now)
    }

    companion object {
        private val APP_KEY = Regex("^[a-z][a-z0-9-]{1,39}$")

        fun open(
            id: UUID, title: String, description: String?, severity: Severity, appKey: String?, organizationId: UUID?,
            source: IncidentSource, fingerprint: String?, createdBy: String, now: Instant,
        ): Incident {
            val t = title.trim()
            if (t.length !in 3..200) throw InvalidInputException("title must have 3-200 characters")
            if (appKey != null && !APP_KEY.matches(appKey)) throw InvalidInputException("invalid app key")
            return Incident(
                id, t, description?.trim()?.take(4000)?.takeIf { it.isNotEmpty() }, severity, IncidentStatus.OPEN, appKey, organizationId,
                source, fingerprint, null, createdBy, now, now, null, null, 0,
            )
        }
    }
}
