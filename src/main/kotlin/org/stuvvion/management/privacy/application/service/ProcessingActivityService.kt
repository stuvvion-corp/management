package org.stuvvion.management.privacy.application.service

import java.time.Clock
import java.util.UUID
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.privacy.application.command.SaveProcessingActivityCommand
import org.stuvvion.management.privacy.application.port.input.ManageProcessingActivities
import org.stuvvion.management.privacy.application.port.output.ProcessingActivityRepository
import org.stuvvion.management.privacy.domain.model.ProcessingActivity

class ProcessingActivityService(
    private val repo: ProcessingActivityRepository,
    private val audit: PrivacyAudit,
    private val tx: TransactionRunner,
    private val clock: Clock,
) : ManageProcessingActivities {

    override suspend fun create(actor: Actor, command: SaveProcessingActivityCommand, correlationId: String?): ProcessingActivity = tx.inTransaction {
        validate(command)
        val now = clock.instant()
        val item = build(Uuid7.next(now), command, now, now)
        repo.insert(item)
        audit.record(actor, "privacy.processing_activity.created", "processing_activity", item.id.toString(), correlationId)
        item
    }

    override suspend fun update(actor: Actor, id: UUID, command: SaveProcessingActivityCommand, correlationId: String?): ProcessingActivity = tx.inTransaction {
        validate(command)
        val current = repo.findById(id) ?: throw NotFoundException("processing activity not found")
        val item = build(id, command, current.createdAt, clock.instant())
        repo.update(item)
        audit.record(actor, "privacy.processing_activity.updated", "processing_activity", id.toString(), correlationId)
        item
    }

    override suspend fun list(onlyActive: Boolean): List<ProcessingActivity> = repo.list(onlyActive)

    private fun build(id: UUID, c: SaveProcessingActivityCommand, createdAt: java.time.Instant, updatedAt: java.time.Instant) = ProcessingActivity(
        id, c.name.trim(), c.purpose.trim(), c.legalBasis, c.dataCategories.map { it.trim() }, c.dataSubjects.map { it.trim() },
        c.recipients.map { it.trim() }, c.processors.map { it.trim() }, c.retentionPeriod.trim(), c.internationalTransfers?.trim()?.ifBlank { null },
        c.securityMeasures.map { it.trim() }, c.owner.trim(), c.active, createdAt, updatedAt,
    )

    private fun validate(c: SaveProcessingActivityCommand) {
        if (c.name.isBlank() || c.name.length > 150) throw InvalidInputException("name must be 1-150 characters")
        if (c.purpose.isBlank() || c.purpose.length > 500) throw InvalidInputException("purpose must be 1-500 characters")
        if (c.dataCategories.isEmpty() || c.dataCategories.any { it.isBlank() }) throw InvalidInputException("dataCategories is required")
        if (c.dataSubjects.isEmpty()) throw InvalidInputException("dataSubjects is required")
        if (c.retentionPeriod.isBlank() || c.retentionPeriod.length > 200) throw InvalidInputException("retentionPeriod is required")
        if (c.owner.isBlank() || c.owner.length > 100) throw InvalidInputException("owner is required")
    }
}
