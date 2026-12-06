package org.stuvvion.management.approvals.application.service

import java.time.Clock
import java.time.Duration
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.stuvvion.management.approvals.api.ApprovalApi
import org.stuvvion.management.approvals.application.command.RequestApprovalCommand
import org.stuvvion.management.approvals.application.port.input.CancelApproval
import org.stuvvion.management.approvals.application.port.input.DecideApproval
import org.stuvvion.management.approvals.application.port.input.ExpireApprovals
import org.stuvvion.management.approvals.application.port.input.GetApproval
import org.stuvvion.management.approvals.application.port.input.ListApprovals
import org.stuvvion.management.approvals.application.port.input.RequestApproval
import org.stuvvion.management.approvals.application.port.output.ApprovalReader
import org.stuvvion.management.approvals.application.port.output.ApprovalRepository
import org.stuvvion.management.approvals.application.query.ApprovalCursor
import org.stuvvion.management.approvals.application.query.ListApprovalsQuery
import org.stuvvion.management.approvals.application.result.ApprovalPage
import org.stuvvion.management.approvals.domain.model.ApprovalRequest
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.shared.domain.util.Uuid7

class ApprovalService(
    private val repository: ApprovalRepository,
    private val reader: ApprovalReader,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
) : RequestApproval, DecideApproval, CancelApproval, GetApproval, ListApprovals, ExpireApprovals, ApprovalApi {

    private fun now() = clock.instant().truncatedTo(ChronoUnit.MICROS)

    override suspend fun request(command: RequestApprovalCommand, actor: Actor, correlationId: String?): ApprovalRequest {
        val now = now()
        val created = ApprovalRequest.create(
            Uuid7.next(now), command.action, command.targetType, command.targetId, command.organizationId,
            actor.id, command.reason, command.ttlMinutes?.let { Duration.ofMinutes(it) }, now,
        )
        val approval = if (command.selfApprove) created.selfApproved(now) else created
        return tx.inTransaction {
            val saved = repository.insert(approval)
            record(saved, actor, if (command.selfApprove) "approval.self_approve" else "approval.request", correlationId)
            saved
        }
    }

    override suspend fun decide(
        id: UUID, approve: Boolean, note: String?, expectedVersion: Long, actor: Actor, correlationId: String?,
    ): ApprovalRequest {
        val now = now()
        return tx.inTransaction {
            val current = repository.findById(id) ?: throw NotFoundException("approval")
            if (current.version != expectedVersion) throw ConflictException("approval was modified by someone else")
            val saved = repository.update(current.decide(approve, actor.id, note, now), expectedVersion)
                ?: throw ConflictException("approval was modified by someone else")
            record(saved, actor, if (approve) "approval.approve" else "approval.reject", correlationId)
            saved
        }
    }

    override suspend fun cancel(id: UUID, actor: Actor, correlationId: String?): ApprovalRequest {
        val now = now()
        return tx.inTransaction {
            val current = repository.findById(id) ?: throw NotFoundException("approval")
            val saved = repository.update(current.cancel(actor.id, now), current.version)
                ?: throw ConflictException("approval was modified by someone else")
            record(saved, actor, "approval.cancel", correlationId)
            saved
        }
    }

    override suspend fun consume(approvalId: UUID, action: String, targetType: String, targetId: String, requestedBy: String) {
        val now = now()
        tx.inTransaction {
            // Mensaje uniforme: no revela si el id existe, a quién pertenece o por qué no vale.
            val current = repository.findById(approvalId) ?: throw ConflictException("approval is not valid for this operation")
            val saved = repository.update(current.consume(action, targetType, targetId, requestedBy, now), current.version)
                ?: throw ConflictException("approval is not valid for this operation")
            record(saved, Actor(requestedBy, ActorType.PLATFORM_USER), "approval.consume", null)
        }
    }

    override suspend fun get(id: UUID): ApprovalRequest = reader.findById(id) ?: throw NotFoundException("approval")

    override suspend fun list(query: ListApprovalsQuery): ApprovalPage {
        val limit = query.limit.coerceIn(1, MAX_PAGE)
        val rows = reader.list(query.copy(limit = limit + 1))
        val items = rows.take(limit)
        return ApprovalPage(items, if (rows.size > limit) items.last().let { ApprovalCursor(it.createdAt, it.id) } else null)
    }

    override suspend fun expire(): Long = tx.inTransaction {
        val count = repository.expire(now())
        if (count > 0) {
            audit.record(
                AuditRecord(
                    actor = Actor("approvals-scheduler", ActorType.SYSTEM), action = "approval.expire", targetType = "approval",
                    targetId = null, organizationId = null, outcome = AuditOutcome.SUCCESS, correlationId = null,
                    metadata = mapOf("count" to count.toString()),
                ),
            )
        }
        count
    }

    private suspend fun record(a: ApprovalRequest, actor: Actor, action: String, correlationId: String?) =
        audit.record(
            AuditRecord(
                actor = actor, action = action, targetType = "approval", targetId = a.id.toString(), organizationId = a.organizationId,
                outcome = AuditOutcome.SUCCESS, correlationId = correlationId,
                metadata = mapOf("operation" to a.action, "target_type" to a.targetType, "target_id" to a.targetId, "status" to a.status.name),
            ),
        )

    private companion object { const val MAX_PAGE = 200 }
}
