package org.stuvvion.management.privacy.application.service

import java.time.Clock
import java.util.UUID
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.privacy.application.command.RegisterBreachCommand
import org.stuvvion.management.privacy.application.command.UpdateBreachCommand
import org.stuvvion.management.privacy.application.port.input.ManageBreaches
import org.stuvvion.management.privacy.application.port.output.BreachIncidentRepository
import org.stuvvion.management.privacy.domain.model.BreachIncident
import org.stuvvion.management.privacy.domain.model.BreachStatus

class BreachService(
    private val repo: BreachIncidentRepository,
    private val audit: PrivacyAudit,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val settings: PrivacySettings,
) : ManageBreaches {

    override suspend fun register(actor: Actor, command: RegisterBreachCommand, correlationId: String?): BreachIncident = tx.inTransaction {
        if (command.title.isBlank() || command.title.length > 200) throw InvalidInputException("title must be 1-200 characters")
        if (command.description.isBlank() || command.description.length > 4000) throw InvalidInputException("description must be 1-4000 characters")
        if (command.affectedSubjectsEstimate != null && command.affectedSubjectsEstimate < 0) throw InvalidInputException("affectedSubjectsEstimate must be >= 0")
        val now = clock.instant()
        val detected = command.detectedAt ?: now
        if (detected.isAfter(now.plusSeconds(60))) throw InvalidInputException("detectedAt cannot be in the future")
        val item = BreachIncident(Uuid7.next(now), command.title.trim(), command.description.trim(), command.severity, BreachStatus.DETECTED, detected,
            command.dataCategories.map { it.trim() }.filter { it.isNotEmpty() }, command.affectedSubjectsEstimate,
            detected.plus(settings.breachAuthorityNotification), null, null, null, null, actor.id, now)
        repo.insert(item)
        audit.record(actor, "privacy.breach.registered", "breach", item.id.toString(), correlationId,
            mapOf("severity" to item.severity.name, "authorityDeadline" to item.authorityNotificationDueAt.toString()))
        item
    }

    override suspend fun update(actor: Actor, id: UUID, command: UpdateBreachCommand, correlationId: String?): BreachIncident = tx.inTransaction {
        val current = repo.findById(id) ?: throw NotFoundException("breach not found")
        if (current.status == BreachStatus.CLOSED) throw ConflictException("breach is closed")
        val next = command.status ?: current.status
        if (next != current.status && !current.status.canMoveTo(next)) throw ConflictException("cannot move from ${current.status} to $next")
        val now = clock.instant()
        val updated = current.copy(
            status = next,
            containment = command.containment?.trim()?.ifBlank { null } ?: current.containment,
            rootCause = command.rootCause?.trim()?.ifBlank { null } ?: current.rootCause,
            authorityNotifiedAt = current.authorityNotifiedAt ?: if (command.authorityNotified) now else null,
            subjectsNotifiedAt = current.subjectsNotifiedAt ?: if (command.subjectsNotified) now else null,
            updatedAt = now,
        )
        repo.update(updated)
        audit.record(actor, "privacy.breach.updated", "breach", id.toString(), correlationId,
            mapOf("status" to next.name, "authorityNotified" to (updated.authorityNotifiedAt != null).toString(), "lateNotification" to
                (updated.authorityNotifiedAt?.isAfter(updated.authorityNotificationDueAt) == true).toString()))
        updated
    }

    override suspend fun list(limit: Int): List<BreachIncident> = repo.list(limit.coerceIn(1, 200))
}
