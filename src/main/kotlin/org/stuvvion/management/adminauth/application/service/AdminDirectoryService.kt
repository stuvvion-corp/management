package org.stuvvion.management.adminauth.application.service

import java.time.Clock
import java.util.UUID
import org.stuvvion.management.approvals.api.ApprovalApi
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.ForbiddenOperationException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.adminauth.application.command.ClientInfo
import org.stuvvion.management.adminauth.application.command.CreateAdminCommand
import org.stuvvion.management.adminauth.application.command.ResetAdminMfaCommand
import org.stuvvion.management.adminauth.application.port.input.ManageAdmins
import org.stuvvion.management.adminauth.application.port.output.AdminSessionRepository
import org.stuvvion.management.adminauth.application.port.output.AdminUserRepository
import org.stuvvion.management.adminauth.application.port.output.AuthMailer
import org.stuvvion.management.adminauth.application.port.output.OneTimeTokenRepository
import org.stuvvion.management.adminauth.application.port.output.RecoveryCodeRepository
import org.stuvvion.management.adminauth.domain.model.AdminRoles
import org.stuvvion.management.adminauth.domain.model.AdminUser
import org.stuvvion.management.adminauth.domain.model.TokenPurpose
import org.stuvvion.management.adminauth.domain.service.OpaqueTokens

class AdminDirectoryService(
    private val users: AdminUserRepository,
    private val sessions: AdminSessionRepository,
    private val tokens: OneTimeTokenRepository,
    private val recovery: RecoveryCodeRepository,
    private val approvals: ApprovalApi,
    private val mailer: AuthMailer,
    private val audit: AuthAudit,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val settings: AuthSettings,
) : ManageAdmins {

    override suspend fun list(limit: Int): List<AdminUser> = users.list(limit.coerceIn(1, 200))

    override suspend fun create(actor: Actor, command: CreateAdminCommand, client: ClientInfo): AdminUser {
        val email = command.email.trim().lowercase()
        if (!EMAIL.matches(email) || email.length > 254) throw InvalidInputException("invalid email")
        val name = command.displayName.trim().also { if (it.length !in 1..100) throw InvalidInputException("displayName must be 1-100 characters") }
        validateRoles(command.roles)
        requireSuperAdminToChange(actor, emptySet(), command.roles)
        val (user, token) = tx.inTransaction {
            if (users.findByEmail(email) != null) throw ConflictException("an administrator with that email already exists")
            val now = clock.instant()
            val created = AdminUser(Uuid7.next(now), email, name, null, true, command.roles, null, null, null, 0, null, null, null, now, now)
            users.insert(created)
            val t = OpaqueTokens.newToken()
            tokens.insert(created.id, TokenPurpose.INVITE, OpaqueTokens.hash(t), now.plus(settings.inviteTokenTtl), now)
            audit.record(actor.id, "admin.created", created.id.toString(), AuditOutcome.SUCCESS, client, mapOf("roles" to command.roles.sorted().joinToString(",")))
            created to t
        }
        mailer.sendInvitation(user.email, user.displayName, token)
        return user
    }

    override suspend fun setRoles(actor: Actor, targetId: UUID, roles: Set<String>, reason: String, client: ClientInfo): AdminUser = tx.inTransaction {
        val why = requireReason(reason)
        validateRoles(roles)
        val target = load(targetId)
        requireSuperAdminToChange(actor, target.roles, roles)
        if ("platform-admin" in target.roles && "platform-admin" !in roles) guardLastAdmin(actor, target, "demote")
        if (AdminRoles.SUPERADMIN in target.roles && AdminRoles.SUPERADMIN !in roles) guardLastSuperAdmin(target, "demote")
        val updated = target.copy(roles = roles, updatedAt = clock.instant())
        users.update(updated)
        sessions.revokeAll(targetId, null, "roles_changed", clock.instant()) // el JWT lleva los roles: se fuerza reemisión
        audit.record(actor.id, "admin.roles.changed", targetId.toString(), AuditOutcome.SUCCESS, client, mapOf("reason" to why, "roles" to roles.sorted().joinToString(",")))
        updated
    }

    override suspend fun setEnabled(actor: Actor, targetId: UUID, enabled: Boolean, reason: String, client: ClientInfo): AdminUser = tx.inTransaction {
        val why = requireReason(reason)
        val target = load(targetId)
        if (!enabled) { guardLastAdmin(actor, target, "disable"); if (AdminRoles.SUPERADMIN in target.roles) guardLastSuperAdmin(target, "disable") }
        val now = clock.instant()
        val updated = target.copy(enabled = enabled, updatedAt = now)
        users.update(updated)
        if (!enabled) sessions.revokeAll(targetId, null, "account_disabled", now)
        audit.record(actor.id, if (enabled) "admin.enabled" else "admin.disabled", targetId.toString(), AuditOutcome.SUCCESS, client, mapOf("reason" to why))
        updated
    }

    override suspend fun revokeSessions(actor: Actor, targetId: UUID, reason: String, client: ClientInfo) = tx.inTransaction {
        val why = requireReason(reason)
        load(targetId)
        val n = sessions.revokeAll(targetId, null, "revoked_by_admin", clock.instant())
        audit.record(actor.id, "admin.sessions.revoked", targetId.toString(), AuditOutcome.SUCCESS, client, mapOf("reason" to why, "revoked" to n.toString()))
    }

    override suspend fun resendInvitation(actor: Actor, targetId: UUID, client: ClientInfo) {
        val (user, token) = tx.inTransaction {
            val target = load(targetId)
            if (target.passwordHash != null) throw ConflictException("the administrator already set a password")
            val now = clock.instant()
            tokens.invalidateAll(targetId, TokenPurpose.INVITE)
            val t = OpaqueTokens.newToken()
            tokens.insert(targetId, TokenPurpose.INVITE, OpaqueTokens.hash(t), now.plus(settings.inviteTokenTtl), now)
            audit.record(actor.id, "admin.invitation.resent", targetId.toString(), AuditOutcome.SUCCESS, client)
            target to t
        }
        mailer.sendInvitation(user.email, user.displayName, token)
    }

    override suspend fun resetMfa(actor: Actor, command: ResetAdminMfaCommand, client: ClientInfo) = tx.inTransaction {
        val why = requireReason(command.reason)
        if (command.targetId.toString() == actor.id) throw ForbiddenOperationException("you cannot reset your own MFA")
        val target = load(command.targetId)
        val approvalId = command.approvalId ?: throw InvalidInputException("approvalId is required")
        // Cuatro ojos: otra persona debe haber aprobado exactamente esta acción sobre este administrador; uso único.
        approvals.consume(approvalId, APPROVAL_ACTION, "admin", target.id.toString(), actor.id)
        val now = clock.instant()
        users.update(target.copy(mfaSecretEnc = null, mfaConfirmedAt = null, mfaLastStep = null, updatedAt = now))
        recovery.deleteAll(target.id)
        sessions.revokeAll(target.id, null, "mfa_reset", now)
        audit.record(actor.id, "admin.mfa.reset", target.id.toString(), AuditOutcome.SUCCESS, client, mapOf("reason" to why, "approvalId" to approvalId.toString()))
    }

    private suspend fun guardLastAdmin(actor: Actor, target: AdminUser, verb: String) {
        if (target.id.toString() == actor.id) throw ForbiddenOperationException("you cannot $verb yourself")
        if ("platform-admin" in target.roles && target.enabled && users.countActiveWithRole("platform-admin") <= 1)
            throw ForbiddenOperationException("cannot $verb the last active platform-admin")
    }

    /** Only a super admin may grant or remove the super-admin role. */
    private suspend fun requireSuperAdminToChange(actor: Actor, before: Set<String>, after: Set<String>) {
        val touches = (AdminRoles.SUPERADMIN in before) != (AdminRoles.SUPERADMIN in after)
        if (!touches) return
        val me = runCatching { UUID.fromString(actor.id) }.getOrNull()?.let { users.findById(it) }
        if (me == null || AdminRoles.SUPERADMIN !in me.roles) throw ForbiddenOperationException("only a super admin can change the super-admin role")
    }

    private suspend fun guardLastSuperAdmin(target: AdminUser, verb: String) {
        if (target.enabled && users.countActiveWithRole(AdminRoles.SUPERADMIN) <= 1) throw ForbiddenOperationException("cannot $verb the last active super admin")
    }

    private fun validateRoles(roles: Set<String>) {
        if (roles.isEmpty() || !AdminRoles.ALL.containsAll(roles)) throw InvalidInputException("roles must be a non-empty subset of ${AdminRoles.ALL.sorted()}")
    }

    private fun requireReason(raw: String): String = raw.trim().also { if (it.length !in 5..300) throw InvalidInputException("reason must be 5-300 characters") }

    private suspend fun load(id: UUID): AdminUser = users.findById(id) ?: throw NotFoundException("administrator not found")

    companion object {
        const val APPROVAL_ACTION = "admin.mfa.reset"
        private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    }
}
