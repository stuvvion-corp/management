package org.stuvvion.management.tenantauth.application.service

import java.time.Clock
import java.time.Instant
import java.util.UUID
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.organizations.api.OrganizationProvisioner
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.tenantauth.application.command.TenantClientInfo
import org.stuvvion.management.tenantauth.application.port.input.AuthenticateTenant
import org.stuvvion.management.tenantauth.application.port.output.TenantAccessTokenIssuer
import org.stuvvion.management.tenantauth.application.port.output.TenantPasswordHasher
import org.stuvvion.management.tenantauth.application.port.output.TenantSessionRepository
import org.stuvvion.management.tenantauth.application.port.output.TenantUserRepository
import org.stuvvion.management.tenantauth.application.result.TenantTokens
import org.stuvvion.management.tenantauth.domain.model.TenantSession
import org.stuvvion.management.tenantauth.domain.model.TenantUser
import org.stuvvion.management.tenantauth.domain.service.TenantOpaqueTokens
import org.stuvvion.management.tenantauth.domain.service.TenantScopes

class TenantAuthenticationService(
    private val users: TenantUserRepository,
    private val sessions: TenantSessionRepository,
    private val hasher: TenantPasswordHasher,
    private val issuer: TenantAccessTokenIssuer,
    private val organizations: OrganizationProvisioner,
    private val audit: TenantAuditor,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val settings: TenantAuthSettings,
) : AuthenticateTenant {

    override suspend fun login(email: String, password: String, client: TenantClientInfo): TenantTokens? = tx.inTransaction {
        val now = clock.instant()
        val normalized = email.trim().lowercase()
        val user = users.findByEmail(normalized)
        // Se verifica SIEMPRE el hash (también si el usuario no existe) para no revelar cuentas por tiempo de respuesta.
        val passwordOk = hasher.matches(password, user?.passwordHash)
        if (user == null) {
            audit.record(null, null, "tenant.login", AuditOutcome.DENIED, client, mapOf("reason" to "unknown_account", "emailTag" to audit.emailTag(normalized)))
            return@inTransaction null
        }
        val reason = when {
            !user.enabled -> "disabled"
            user.isLocked(now) -> "locked"
            user.passwordHash == null -> "no_password"
            !passwordOk -> "bad_password"
            organizations.find(user.organizationId)?.active != true -> "organization_inactive"
            else -> null
        }
        if (reason != null) {
            if (reason == "bad_password") registerFailure(user, now)
            audit.record(user.id, user.organizationId, "tenant.login", AuditOutcome.DENIED, client, mapOf("reason" to reason))
            return@inTransaction null
        }
        startSession(user, client, now)
    }

    override suspend fun refresh(refreshToken: String, client: TenantClientInfo): TenantTokens? = tx.inTransaction {
        val now = clock.instant()
        val hash = TenantOpaqueTokens.hash(refreshToken)
        sessions.findByPreviousRefreshHash(hash)?.let { reused ->
            // Un refresh ya rotado se presentó de nuevo: posible robo. Se revoca la sesión completa.
            sessions.revoke(reused.id, reused.userId, "refresh_reuse", now)
            audit.record(reused.userId, null, "tenant.refresh.reuse_detected", AuditOutcome.DENIED, client, mapOf("sessionId" to reused.id.toString()))
            return@inTransaction null
        }
        val session = sessions.findByRefreshHash(hash) ?: return@inTransaction null
        if (session.revokedAt != null || !session.expiresAt.isAfter(now) || !session.createdAt.plus(settings.sessionAbsoluteMax).isAfter(now)) return@inTransaction null
        val user = users.findById(session.userId)?.takeIf { it.enabled } ?: return@inTransaction null
        if (organizations.find(user.organizationId)?.active != true) return@inTransaction null
        val newRefresh = TenantOpaqueTokens.newToken()
        val expiry = minOf(now.plus(settings.refreshTtl), session.createdAt.plus(settings.sessionAbsoluteMax))
        if (!sessions.rotate(session.id, hash, TenantOpaqueTokens.hash(newRefresh), now, expiry)) return@inTransaction null
        // Los scopes se recalculan: verificar el correo surte efecto al renovar.
        TenantTokens(issuer.issue(user, session.id, TenantScopes.forUser(user.role, user.emailVerified)), newRefresh, issuer.ttlSeconds)
    }

    override suspend fun logout(userId: UUID, sessionId: UUID, client: TenantClientInfo) {
        tx.inTransaction {
            sessions.revoke(sessionId, userId, "logout", clock.instant())
            audit.record(userId, null, "tenant.logout", AuditOutcome.SUCCESS, client, mapOf("sessionId" to sessionId.toString()))
        }
    }

    override suspend fun openSso(userId: UUID, sessionId: UUID, client: TenantClientInfo): String? = tx.inTransaction {
        val now = clock.instant()
        if (!sessions.isActive(sessionId, now)) return@inTransaction null
        val user = users.findById(userId)?.takeIf { it.enabled } ?: return@inTransaction null
        val token = TenantOpaqueTokens.newToken()
        sessions.insert(
            TenantSession(Uuid7.next(now), user.id, TenantOpaqueTokens.hash(token), null, client.ip?.take(64), client.userAgent?.take(200), now, now, now.plus(settings.refreshTtl), null),
        )
        audit.record(user.id, user.organizationId, "tenant.sso.opened", AuditOutcome.SUCCESS, client)
        token
    }

    override suspend fun exchangeSso(ssoToken: String, client: TenantClientInfo): TenantTokens? = tx.inTransaction {
        val now = clock.instant()
        val session = sessions.findByRefreshHash(TenantOpaqueTokens.hash(ssoToken)) ?: return@inTransaction null
        if (session.revokedAt != null || !session.expiresAt.isAfter(now) || !session.createdAt.plus(settings.sessionAbsoluteMax).isAfter(now)) return@inTransaction null
        val user = users.findById(session.userId)?.takeIf { it.enabled } ?: return@inTransaction null
        if (organizations.find(user.organizationId)?.active != true) return@inTransaction null
        val tokens = startSession(user, client, now)
        audit.record(user.id, user.organizationId, "tenant.sso.exchanged", AuditOutcome.SUCCESS, client)
        tokens
    }

    override suspend fun closeSso(ssoToken: String, client: TenantClientInfo) {
        tx.inTransaction {
            val session = sessions.findByRefreshHash(TenantOpaqueTokens.hash(ssoToken)) ?: return@inTransaction
            sessions.revoke(session.id, session.userId, "sso_logout", clock.instant())
            audit.record(session.userId, null, "tenant.sso.closed", AuditOutcome.SUCCESS, client)
        }
    }

    private suspend fun startSession(user: TenantUser, client: TenantClientInfo, now: Instant): TenantTokens {
        val sessionId = Uuid7.next(now)
        val refresh = TenantOpaqueTokens.newToken()
        sessions.insert(
            TenantSession(sessionId, user.id, TenantOpaqueTokens.hash(refresh), null, client.ip?.take(64), client.userAgent?.take(200), now, now, now.plus(settings.refreshTtl), null),
        )
        users.registerSuccessfulLogin(user.id, now)
        audit.record(user.id, user.organizationId, "tenant.login", AuditOutcome.SUCCESS, client, mapOf("sessionId" to sessionId.toString()))
        return TenantTokens(issuer.issue(user, sessionId, TenantScopes.forUser(user.role, user.emailVerified)), refresh, issuer.ttlSeconds)
    }

    private suspend fun registerFailure(user: TenantUser, now: Instant) {
        users.registerFailedLogin(user.id, settings.maxFailedAttempts, now.plus(settings.lockDuration), now)
    }
}
