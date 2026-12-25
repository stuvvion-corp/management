package org.stuvvion.management.tenantauth.application.service

import java.time.Clock
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.organizations.api.OrganizationProvisioner
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.tenantauth.application.port.input.ManageOrganizationMembers
import org.stuvvion.management.tenantauth.application.port.output.TenantMailer
import org.stuvvion.management.tenantauth.application.port.output.TenantSessionRepository
import org.stuvvion.management.tenantauth.application.port.output.TenantTokenRepository
import org.stuvvion.management.tenantauth.application.port.output.TenantUserRepository
import org.stuvvion.management.tenantauth.application.result.TenantMember
import org.stuvvion.management.tenantauth.domain.model.TenantRole
import org.stuvvion.management.tenantauth.domain.model.TenantTokenPurpose
import org.stuvvion.management.tenantauth.domain.model.TenantUser
import org.stuvvion.management.tenantauth.domain.service.TenantOpaqueTokens

/**
 * Invitations issued by a platform administrator. Same invite token and e-mail as the owner's own invitations: the person
 * defines the password through the link (which also verifies the e-mail), so no password ever passes through Manager.
 */
class PlatformOrganizationMembersService(
    private val users: TenantUserRepository,
    private val tokens: TenantTokenRepository,
    private val sessions: TenantSessionRepository,
    private val mailer: TenantMailer,
    private val organizations: OrganizationProvisioner,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val settings: TenantAuthSettings,
) : ManageOrganizationMembers {

    override suspend fun list(organizationId: UUID): List<TenantMember> {
        organizations.find(organizationId) ?: throw NotFoundException("organization")
        return users.listByOrganization(organizationId, MAX_MEMBERS).map {
            TenantMember(it.id, it.email, it.displayName, it.role.name, it.enabled, it.emailVerified, it.passwordHash == null, it.createdAt)
        }
    }

    override suspend fun invite(
        organizationId: UUID, email: String, displayName: String, role: TenantRole, actor: Actor, correlationId: String?,
    ): TenantMember {
        val normalized = normalize(email)
        val name = displayName.trim()
        if (name.isEmpty() || name.length > 120 || name.any { it.isISOControl() }) throw InvalidInputException("displayName must be 1-120 characters")
        val issued = tx.inTransaction {
            val org = organizations.find(organizationId) ?: throw NotFoundException("organization")
            if (!org.active) throw ConflictException("the organization is not active")
            // One customer account per e-mail across all organizations (unique index); the platform administrator account is separate.
            if (users.findByEmail(normalized) != null) throw ConflictException("that email already has a customer account")
            val now = clock.instant()
            val user = TenantUser(
                id = Uuid7.next(now), organizationId = org.id, email = normalized, displayName = name, passwordHash = null,
                role = role, enabled = true, emailVerifiedAt = null, termsAcceptedAt = null, failedAttempts = 0, lockedUntil = null,
                passwordChangedAt = null, lastLoginAt = null, createdAt = now, updatedAt = now,
            )
            users.insert(user)
            val token = TenantOpaqueTokens.newToken()
            tokens.insert(user.id, TenantTokenPurpose.INVITE, null, TenantOpaqueTokens.hash(token), now.plus(settings.inviteTokenTtl), now)
            audit.record(
                AuditRecord(
                    actor, "tenant.member.invited_by_platform", "tenant_user", user.id.toString(), org.id, AuditOutcome.SUCCESS, correlationId,
                    mapOf("role" to role.name),
                ),
            )
            Issued(TenantMember(user.id, user.email, user.displayName, user.role.name, true, false, true, now), org.name, token)
        }
        send(issued)
        return issued.member
    }

    override suspend fun changeEmail(organizationId: UUID, memberId: UUID, email: String, actor: Actor, correlationId: String?): TenantMember {
        val normalized = normalize(email)
        val issued = tx.inTransaction {
            val org = organizations.find(organizationId) ?: throw NotFoundException("organization")
            if (!org.active) throw ConflictException("the organization is not active")
            val user = users.findById(memberId)?.takeIf { it.organizationId == org.id } ?: throw NotFoundException("member")
            if (user.email == normalized) throw InvalidInputException("the new email is the current one")
            if (users.findByEmail(normalized) != null) throw ConflictException("that email already has a customer account")
            val now = clock.instant()
            // Whoever reads the old mailbox or knows the old password must lose access: nothing issued before survives.
            val moved = user.copy(email = normalized, passwordHash = null, emailVerifiedAt = null, failedAttempts = 0, lockedUntil = null, updatedAt = now)
            users.update(moved)
            sessions.revokeAll(user.id, null, "email_changed", now)
            TenantTokenPurpose.entries.forEach { tokens.invalidateAll(user.id, it) }
            val token = TenantOpaqueTokens.newToken()
            tokens.insert(user.id, TenantTokenPurpose.INVITE, null, TenantOpaqueTokens.hash(token), now.plus(settings.inviteTokenTtl), now)
            audit.record(AuditRecord(actor, "tenant.member.email_changed_by_platform", "tenant_user", user.id.toString(), org.id, AuditOutcome.SUCCESS, correlationId))
            Issued(TenantMember(moved.id, moved.email, moved.displayName, moved.role.name, moved.enabled, false, true, moved.createdAt), org.name, token)
        }
        send(issued)
        return issued.member
    }

    private fun normalize(email: String): String {
        val normalized = email.trim().lowercase()
        if (normalized.length > 254 || !EMAIL.matches(normalized)) throw InvalidInputException("invalid email")
        return normalized
    }

    // The account and token are committed; a mail outage must not undo them (the person can use "forgot password" with the same e-mail).
    private suspend fun send(issued: Issued) {
        try { mailer.sendInvitation(issued.member.email, issued.member.displayName, issued.organization, INVITER, issued.token) }
        catch (e: CancellationException) { throw e } catch (_: Exception) { }
    }

    private class Issued(val member: TenantMember, val organization: String, val token: String)

    private companion object {
        const val MAX_MEMBERS = 200
        const val INVITER = "STUVVION"
        val EMAIL = Regex("^[^@\\s]+@[^@\\s]+$")
    }
}
