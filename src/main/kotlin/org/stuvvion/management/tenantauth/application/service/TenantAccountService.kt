package org.stuvvion.management.tenantauth.application.service

import java.time.Clock
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.organizations.api.OrganizationProvisioner
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.ForbiddenOperationException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.tenantauth.application.command.TenantClientInfo
import org.stuvvion.management.tenantauth.application.port.input.ManageTenantAccount
import org.stuvvion.management.tenantauth.application.port.output.TenantMailer
import org.stuvvion.management.tenantauth.application.port.output.TenantPasswordHasher
import org.stuvvion.management.tenantauth.application.port.output.TenantSessionRepository
import org.stuvvion.management.tenantauth.application.port.output.TenantTokenRepository
import org.stuvvion.management.tenantauth.application.port.output.TenantUserRepository
import org.stuvvion.management.tenantauth.application.result.TenantMember
import org.stuvvion.management.tenantauth.application.result.TenantProfile
import org.stuvvion.management.tenantauth.domain.model.TenantRole
import org.stuvvion.management.tenantauth.domain.model.TenantTokenPurpose
import org.stuvvion.management.tenantauth.domain.model.TenantUser
import org.stuvvion.management.tenantauth.domain.service.TenantOpaqueTokens
import org.stuvvion.management.tenantauth.domain.service.TenantPasswordPolicy

class TenantAccountService(
    private val users: TenantUserRepository,
    private val sessions: TenantSessionRepository,
    private val tokens: TenantTokenRepository,
    private val hasher: TenantPasswordHasher,
    private val mailer: TenantMailer,
    private val organizations: OrganizationProvisioner,
    private val audit: TenantAuditor,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val settings: TenantAuthSettings,
) : ManageTenantAccount {

    override suspend fun profile(userId: UUID): TenantProfile {
        val user = users.findById(userId)?.takeIf { it.enabled } ?: throw NotFoundException("user")
        val org = organizations.find(user.organizationId) ?: throw NotFoundException("organization")
        return TenantProfile(user.id, user.email, user.displayName, user.role.name, user.emailVerified, org.id, org.slug, org.name, user.lastLoginAt)
    }

    override suspend fun changePassword(userId: UUID, sessionId: UUID, current: String, new: String, client: TenantClientInfo) {
        // El fallo de la contraseña actual se registra (y se confirma) ANTES de lanzar la excepción: dentro de la transacción se perdería.
        val accepted = tx.inTransaction {
            val now = clock.instant()
            val user = users.findById(userId)?.takeIf { it.enabled } ?: throw NotFoundException("user")
            if (user.isLocked(now)) throw ForbiddenOperationException("account temporarily locked")
            if (!hasher.matches(current, user.passwordHash)) {
                users.registerFailedLogin(user.id, settings.maxFailedAttempts, now.plus(settings.lockDuration), now)
                audit.record(user.id, user.organizationId, "tenant.password.change", AuditOutcome.DENIED, client, mapOf("reason" to "bad_current_password"))
                return@inTransaction false
            }
            TenantPasswordPolicy.validate(new, user.email)
            users.update(user.copy(passwordHash = hasher.hash(new), passwordChangedAt = now, failedAttempts = 0, lockedUntil = null, updatedAt = now))
            sessions.revokeAll(user.id, sessionId, "password_changed", now)
            audit.record(user.id, user.organizationId, "tenant.password.change", AuditOutcome.SUCCESS, client)
            true
        }
        if (!accepted) throw ForbiddenOperationException("invalid current password")
    }

    override suspend fun members(ownerId: UUID): List<TenantMember> {
        val owner = requireOwner(ownerId)
        return users.listByOrganization(owner.organizationId, MAX_MEMBERS).map {
            TenantMember(it.id, it.email, it.displayName, it.role.name, it.enabled, it.emailVerified, it.passwordHash == null, it.createdAt)
        }
    }

    override suspend fun invite(ownerId: UUID, email: String, displayName: String, client: TenantClientInfo) {
        val normalized = email.trim().lowercase()
        if (normalized.length > 254 || !EMAIL.matches(normalized)) throw InvalidInputException("invalid email")
        val name = displayName.trim()
        if (name.isEmpty() || name.length > 120 || name.any { it.isISOControl() }) throw InvalidInputException("displayName must be 1-120 characters")
        val issued = tx.inTransaction {
            val owner = requireOwner(ownerId)
            if (!owner.emailVerified) throw ForbiddenOperationException("verify your email before inviting people")
            if (users.findByEmail(normalized) != null) throw ConflictException("that email already has an account")
            val org = organizations.find(owner.organizationId) ?: throw NotFoundException("organization")
            val now = clock.instant()
            val member = TenantUser(
                id = Uuid7.next(now), organizationId = owner.organizationId, email = normalized, displayName = name, passwordHash = null,
                role = TenantRole.MEMBER, enabled = true, emailVerifiedAt = null, termsAcceptedAt = null, failedAttempts = 0, lockedUntil = null,
                passwordChangedAt = null, lastLoginAt = null, createdAt = now, updatedAt = now,
            )
            users.insert(member)
            val token = TenantOpaqueTokens.newToken()
            tokens.insert(member.id, TenantTokenPurpose.INVITE, null, TenantOpaqueTokens.hash(token), now.plus(settings.inviteTokenTtl), now)
            audit.record(owner.id, owner.organizationId, "tenant.member.invited", AuditOutcome.SUCCESS, client, mapOf("memberId" to member.id.toString()))
            InviteMail(member.email, member.displayName, org.name, owner.displayName, token)
        }
        try { mailer.sendInvitation(issued.to, issued.name, issued.organization, issued.inviter, issued.token) }
        catch (e: CancellationException) { throw e } catch (_: Exception) { }
    }

    private suspend fun requireOwner(userId: UUID): TenantUser {
        val user = users.findById(userId)?.takeIf { it.enabled } ?: throw NotFoundException("user")
        if (user.role != TenantRole.OWNER) throw ForbiddenOperationException("only the owner can do that")
        return user
    }

    private class InviteMail(val to: String, val name: String, val organization: String, val inviter: String, val token: String)

    private companion object {
        const val MAX_MEMBERS = 200
        val EMAIL = Regex("^[^@\\s]+@[^@\\s]+$")
    }
}
