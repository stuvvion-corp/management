package org.stuvvion.management.adminauth.application.service

import java.time.Clock
import java.time.Instant
import java.util.UUID
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.adminauth.application.command.ClientInfo
import org.stuvvion.management.adminauth.application.port.input.Authenticate
import org.stuvvion.management.adminauth.application.port.output.AccessTokenIssuer
import org.stuvvion.management.adminauth.application.port.output.AdminSessionRepository
import org.stuvvion.management.adminauth.application.port.output.AdminUserRepository
import org.stuvvion.management.adminauth.application.port.output.OneTimeTokenRepository
import org.stuvvion.management.adminauth.application.port.output.PasswordHasher
import org.stuvvion.management.adminauth.application.port.output.RecoveryCodeRepository
import org.stuvvion.management.adminauth.application.port.output.SecretCipher
import org.stuvvion.management.adminauth.application.result.IssuedTokens
import org.stuvvion.management.adminauth.application.result.LoginResult
import org.stuvvion.management.adminauth.domain.model.AdminSession
import org.stuvvion.management.adminauth.domain.model.AdminUser
import org.stuvvion.management.adminauth.domain.model.TokenPurpose
import org.stuvvion.management.adminauth.domain.service.OpaqueTokens
import org.stuvvion.management.adminauth.domain.service.Totp

class AuthenticationService(
    private val users: AdminUserRepository,
    private val sessions: AdminSessionRepository,
    private val tokens: OneTimeTokenRepository,
    private val recovery: RecoveryCodeRepository,
    private val hasher: PasswordHasher,
    private val cipher: SecretCipher,
    private val issuer: AccessTokenIssuer,
    private val audit: AuthAudit,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val settings: AuthSettings,
) : Authenticate {

    override suspend fun login(email: String, password: String, client: ClientInfo): LoginResult = tx.inTransaction {
        val now = clock.instant()
        val normalized = email.trim().lowercase()
        val user = users.findByEmail(normalized)
        // Se verifica SIEMPRE el hash (también si el usuario no existe) para no revelar cuentas por tiempo de respuesta.
        val passwordOk = hasher.matches(password, user?.passwordHash)
        if (user == null) {
            audit.record(null, "auth.login", null, AuditOutcome.DENIED, client, mapOf("reason" to "unknown_account", "emailTag" to audit.emailTag(normalized)))
            return@inTransaction LoginResult.Rejected
        }
        val reason = when {
            !user.enabled -> "disabled"
            user.isLocked(now) -> "locked"
            user.passwordHash == null -> "no_password"
            !passwordOk -> "bad_password"
            else -> null
        }
        if (reason != null) {
            if (reason == "bad_password") registerFailure(user, now)
            audit.record(user.id.toString(), "auth.login", user.id.toString(), AuditOutcome.DENIED, client, mapOf("reason" to reason))
            return@inTransaction LoginResult.Rejected
        }
        if (user.mfaEnabled) {
            tokens.invalidateAll(user.id, TokenPurpose.MFA_CHALLENGE)
            val challenge = OpaqueTokens.newToken()
            tokens.insert(user.id, TokenPurpose.MFA_CHALLENGE, OpaqueTokens.hash(challenge), now.plus(settings.mfaChallengeTtl), now)
            audit.record(user.id.toString(), "auth.login.password_ok", user.id.toString(), AuditOutcome.SUCCESS, client, mapOf("mfa" to "required"))
            return@inTransaction LoginResult.MfaRequired(challenge)
        }
        LoginResult.Success(startSession(user, client, now, method = "password"))
    }

    override suspend fun twoFactorChallenge(challengeToken: String, code: String?, recoveryCode: String?, client: ClientInfo): IssuedTokens? =
        tx.inTransaction {
            val now = clock.instant()
            val hash = OpaqueTokens.hash(challengeToken)
            val userId = tokens.peek(hash, TokenPurpose.MFA_CHALLENGE, now) ?: return@inTransaction null
            val user = users.findById(userId)?.takeIf { it.enabled && it.mfaEnabled && !it.isLocked(now) } ?: return@inTransaction null
            var method: String? = null
            var step: Long? = null
            if (code != null) {
                step = Totp.verify(cipher.decrypt(user.mfaSecretEnc!!), code.trim(), now.epochSecond, user.mfaLastStep)
                if (step != null) method = "totp"
            } else if (recoveryCode != null && recovery.consume(user.id, OpaqueTokens.hash(OpaqueTokens.normalizeRecovery(recoveryCode)))) {
                method = "recovery_code"
            }
            if (method == null) {
                registerFailure(user, now)
                audit.record(user.id.toString(), "auth.mfa.challenge", user.id.toString(), AuditOutcome.DENIED, client)
                return@inTransaction null
            }
            if (tokens.consume(hash, TokenPurpose.MFA_CHALLENGE, now) == null) return@inTransaction null // otra petición ya lo usó
            val fresh = if (step != null) user.copy(mfaLastStep = step) else user
            startSession(fresh, client, now, method = method)
        }

    override suspend fun refresh(refreshToken: String, client: ClientInfo): IssuedTokens? = tx.inTransaction {
        val now = clock.instant()
        val hash = OpaqueTokens.hash(refreshToken)
        sessions.findByPreviousRefreshHash(hash)?.let { reused ->
            // Un refresh ya rotado se presentó de nuevo: posible robo. Se revoca la sesión completa.
            sessions.revoke(reused.id, reused.userId, "refresh_reuse", now)
            audit.record(reused.userId.toString(), "auth.refresh.reuse_detected", reused.userId.toString(), AuditOutcome.DENIED, client, mapOf("sessionId" to reused.id.toString()))
            return@inTransaction null
        }
        val session = sessions.findByRefreshHash(hash) ?: return@inTransaction null
        if (session.revokedAt != null || !session.expiresAt.isAfter(now) || !session.createdAt.plus(settings.sessionAbsoluteMax).isAfter(now)) return@inTransaction null
        val user = users.findById(session.userId)?.takeIf { it.enabled } ?: return@inTransaction null
        val newRefresh = OpaqueTokens.newToken()
        val expiry = minOf(now.plus(settings.refreshTtl), session.createdAt.plus(settings.sessionAbsoluteMax))
        if (!sessions.rotate(session.id, hash, OpaqueTokens.hash(newRefresh), now, expiry)) return@inTransaction null
        IssuedTokens(issuer.issue(user, session.id), newRefresh, issuer.ttlSeconds)
    }

    override suspend fun logout(userId: UUID, sessionId: UUID, client: ClientInfo) = tx.inTransaction {
        sessions.revoke(sessionId, userId, "logout", clock.instant())
        audit.record(userId.toString(), "auth.logout", userId.toString(), AuditOutcome.SUCCESS, client, mapOf("sessionId" to sessionId.toString()))
    }

    private suspend fun startSession(user: AdminUser, client: ClientInfo, now: Instant, method: String): IssuedTokens {
        val sessionId = Uuid7.next()
        val refresh = OpaqueTokens.newToken()
        sessions.insert(AdminSession(sessionId, user.id, OpaqueTokens.hash(refresh), null, client.ip?.take(64), client.userAgent?.take(200), now, now, now.plus(settings.refreshTtl), null))
        users.registerSuccessfulLogin(user.id, now)
        audit.record(user.id.toString(), "auth.login", user.id.toString(), AuditOutcome.SUCCESS, client, mapOf("method" to method, "sessionId" to sessionId.toString()))
        return IssuedTokens(issuer.issue(user, sessionId), refresh, issuer.ttlSeconds)
    }

    private suspend fun registerFailure(user: AdminUser, now: Instant) {
        users.registerFailedLogin(user.id, settings.maxFailedAttempts, now.plus(settings.lockDuration), now)
    }
}
