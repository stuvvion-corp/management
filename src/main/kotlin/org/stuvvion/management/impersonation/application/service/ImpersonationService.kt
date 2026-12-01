package org.stuvvion.management.impersonation.application.service

import java.time.Clock
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.stuvvion.management.approvals.api.ApprovalApi
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.impersonation.application.command.StartImpersonationCommand
import org.stuvvion.management.impersonation.application.port.input.EndImpersonation
import org.stuvvion.management.impersonation.application.port.input.ExpireImpersonations
import org.stuvvion.management.impersonation.application.port.input.GetImpersonation
import org.stuvvion.management.impersonation.application.port.input.ListImpersonations
import org.stuvvion.management.impersonation.application.port.input.StartImpersonation
import org.stuvvion.management.impersonation.application.port.input.ValidateImpersonation
import org.stuvvion.management.impersonation.application.port.output.ImpersonationReader
import org.stuvvion.management.impersonation.application.port.output.ImpersonationRepository
import org.stuvvion.management.impersonation.application.port.output.ProtectedPrincipalGuard
import org.stuvvion.management.impersonation.application.query.ImpersonationCursor
import org.stuvvion.management.impersonation.application.query.ListImpersonationsQuery
import org.stuvvion.management.impersonation.application.result.ImpersonationContext
import org.stuvvion.management.impersonation.application.result.ImpersonationPage
import org.stuvvion.management.impersonation.application.result.StartedImpersonation
import org.stuvvion.management.impersonation.domain.model.ImpersonationSession
import org.stuvvion.management.impersonation.domain.service.ImpersonationTokens
import org.stuvvion.management.organizations.api.OrganizationLookup
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.ForbiddenOperationException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.shared.domain.util.Uuid7

class ImpersonationService(
    private val repository: ImpersonationRepository,
    private val reader: ImpersonationReader,
    private val guard: ProtectedPrincipalGuard,
    private val organizations: OrganizationLookup,
    private val approvals: ApprovalApi,
    private val requireApproval: Boolean,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
) : StartImpersonation, EndImpersonation, GetImpersonation, ListImpersonations, ValidateImpersonation, ExpireImpersonations {

    private fun now() = clock.instant().truncatedTo(ChronoUnit.MICROS)

    override suspend fun start(command: StartImpersonationCommand, actor: Actor, correlationId: String?): StartedImpersonation {
        val now = now()
        // Un administrador no puede suplantarse a sí mismo ni a otro administrador de plataforma.
        if (command.targetUserId == actor.id || guard.isProtected(command.targetUserId)) {
            deny(actor, command, "protected_target", correlationId)
            throw ForbiddenOperationException("target cannot be impersonated")
        }
        if (!organizations.isActive(command.organizationId)) throw NotFoundException("organization")
        val grant = ImpersonationTokens.generate()
        val session = ImpersonationSession.start(
            Uuid7.next(now), actor.id, command.targetUserId, command.organizationId, command.appKey, command.reason,
            command.durationMinutes, grant.hash, command.deviceInfo, command.approvalId, now,
        )
        val saved = tx.inTransaction {
            if (requireApproval) {
                val approvalId = command.approvalId ?: throw InvalidInputException("approvalId is required")
                approvals.consume(approvalId, APPROVAL_ACTION, "user", command.targetUserId, actor.id)
            }
            repository.expireDue(now) // libera sesiones vencidas antes de aplicar "una activa por administrador"
            val inserted = repository.insert(session)
            audit.record(
                AuditRecord(
                    actor = actor, action = "impersonation.start", targetType = "user", targetId = command.targetUserId,
                    organizationId = command.organizationId, outcome = AuditOutcome.SUCCESS, correlationId = correlationId,
                    metadata = mapOf(
                        "session_id" to inserted.id.toString(), "app_key" to inserted.appKey, "reason" to inserted.reason,
                        "expires_at" to inserted.expiresAt.toString(), "real_actor" to actor.id, "effective_user" to inserted.targetUserId,
                    ),
                ),
            )
            inserted
        }
        return StartedImpersonation(saved, grant.token)
    }

    override suspend fun end(id: UUID, actor: Actor, canRevokeOthers: Boolean, correlationId: String?): ImpersonationSession {
        val now = now()
        return tx.inTransaction {
            val current = repository.findById(id) ?: throw NotFoundException("impersonation")
            if (current.actorId != actor.id && !canRevokeOthers) throw NotFoundException("impersonation") // no revela sesiones ajenas
            val closed = repository.close(current.end(actor.id, now)) ?: return@inTransaction repository.findById(id)!!
            audit.record(
                AuditRecord(
                    actor = actor, action = "impersonation.end", targetType = "user", targetId = closed.targetUserId,
                    organizationId = closed.organizationId, outcome = AuditOutcome.SUCCESS, correlationId = correlationId,
                    metadata = mapOf("session_id" to closed.id.toString(), "status" to closed.status.name, "real_actor" to closed.actorId),
                ),
            )
            closed
        }
    }

    override suspend fun validate(token: String, appKey: String): ImpersonationContext {
        val session = repository.findByTokenHash(ImpersonationTokens.hash(token))
        if (session == null || !session.isUsable(now()) || session.appKey != appKey) throw NotFoundException("impersonation")
        return ImpersonationContext(session.id, session.actorId, session.targetUserId, session.organizationId, session.appKey, session.expiresAt)
    }

    override suspend fun get(id: UUID): ImpersonationSession = reader.findById(id) ?: throw NotFoundException("impersonation")

    override suspend fun list(query: ListImpersonationsQuery): ImpersonationPage {
        val limit = query.limit.coerceIn(1, MAX_PAGE)
        val rows = reader.list(query.copy(limit = limit + 1))
        val items = rows.take(limit)
        return ImpersonationPage(items, if (rows.size > limit) items.last().let { ImpersonationCursor(it.startedAt, it.id) } else null)
    }

    override suspend fun expire(): Long = repository.expireDue(now())

    private suspend fun deny(actor: Actor, c: StartImpersonationCommand, why: String, correlationId: String?) =
        audit.record(
            AuditRecord(
                actor = actor, action = "impersonation.start", targetType = "user", targetId = c.targetUserId,
                organizationId = c.organizationId, outcome = AuditOutcome.DENIED, correlationId = correlationId,
                metadata = mapOf("reason" to why),
            ),
        )

    private companion object {
        const val MAX_PAGE = 200
        const val APPROVAL_ACTION = "impersonation.start"
    }
}
