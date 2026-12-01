package org.stuvvion.management.privacy.application.service

import java.time.Clock
import java.util.UUID
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.privacy.application.command.RegisterSubjectRequestCommand
import org.stuvvion.management.privacy.application.command.TransitionSubjectRequestCommand
import org.stuvvion.management.privacy.application.port.input.ManageDataSubjectRequests
import org.stuvvion.management.privacy.application.port.output.DataSubjectRequestRepository
import org.stuvvion.management.privacy.domain.model.DataSubjectRequest
import org.stuvvion.management.privacy.domain.model.RequestStatus

class DataSubjectRequestService(
    private val repo: DataSubjectRequestRepository,
    private val audit: PrivacyAudit,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val settings: PrivacySettings,
) : ManageDataSubjectRequests {

    override suspend fun register(actor: Actor, command: RegisterSubjectRequestCommand, correlationId: String?): DataSubjectRequest = tx.inTransaction {
        val contact = command.subjectContact.trim()
        if (contact.length !in 3..254) throw InvalidInputException("subjectContact must be 3-254 characters")
        if (command.description.isBlank() || command.description.length > 2000) throw InvalidInputException("description must be 1-2000 characters")
        val now = clock.instant()
        val item = DataSubjectRequest(Uuid7.next(now), command.type, RequestStatus.RECEIVED, contact, command.organizationId, command.description.trim(),
            now, now.plus(settings.subjectRequestResponse), null, null, null, now)
        repo.insert(item)
        audit.record(actor, "privacy.subject_request.registered", "subject_request", item.id.toString(), correlationId, mapOf("type" to item.type.name, "dueAt" to item.dueAt.toString()))
        item
    }

    override suspend fun transition(actor: Actor, id: UUID, command: TransitionSubjectRequestCommand, correlationId: String?): DataSubjectRequest = tx.inTransaction {
        val current = repo.findById(id) ?: throw NotFoundException("subject request not found")
        if (!current.status.canMoveTo(command.next)) throw ConflictException("cannot move from ${current.status} to ${command.next}")
        val resolution = command.resolution?.trim()?.ifBlank { null }
        if (command.next.terminal && (resolution == null || resolution.length > 2000)) throw InvalidInputException("resolution (1-2000 characters) is required to close a request")
        val now = clock.instant()
        val updated = current.copy(
            status = command.next, resolution = resolution ?: current.resolution, handledBy = actor.id,
            completedAt = if (command.next.terminal) now else null, updatedAt = now,
        )
        repo.update(updated)
        audit.record(actor, "privacy.subject_request.${command.next.name.lowercase()}", "subject_request", id.toString(), correlationId,
            mapOf("late" to (command.next.terminal && now.isAfter(current.dueAt)).toString()))
        updated
    }

    override suspend fun list(status: RequestStatus?, overdueOnly: Boolean, limit: Int): List<DataSubjectRequest> {
        val now = clock.instant()
        val items = repo.list(status, limit.coerceIn(1, 200))
        return if (overdueOnly) items.filter { it.isOverdue(now) } else items
    }
}
