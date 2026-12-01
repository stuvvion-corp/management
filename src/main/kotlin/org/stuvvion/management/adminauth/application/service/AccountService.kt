package org.stuvvion.management.adminauth.application.service

import java.time.Clock
import java.time.Instant
import java.util.UUID
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.ForbiddenOperationException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.adminauth.application.command.ClientInfo
import org.stuvvion.management.adminauth.application.port.input.ManageMyAccount
import org.stuvvion.management.adminauth.application.port.output.AdminSessionRepository
import org.stuvvion.management.adminauth.application.port.output.AdminUserRepository
import org.stuvvion.management.adminauth.application.port.output.PasswordHasher
import org.stuvvion.management.adminauth.application.port.output.RecoveryCodeRepository
import org.stuvvion.management.adminauth.application.port.output.SecretCipher
import org.stuvvion.management.adminauth.application.result.AccountOverview
import org.stuvvion.management.adminauth.application.result.TwoFactorSetup
import org.stuvvion.management.adminauth.domain.model.AdminSession
import org.stuvvion.management.adminauth.domain.model.AdminUser
import org.stuvvion.management.adminauth.domain.service.OpaqueTokens
import org.stuvvion.management.adminauth.domain.service.PasswordPolicy
import org.stuvvion.management.adminauth.domain.service.Totp

/** Equivalente a las acciones de cuenta de Fortify: cambio de contraseña, 2FA (activar/confirmar/desactivar/códigos), confirmación de contraseña y sesiones. */
class AccountService(
    private val users: AdminUserRepository,
    private val sessions: AdminSessionRepository,
    private val recovery: RecoveryCodeRepository,
    private val hasher: PasswordHasher,
    private val cipher: SecretCipher,
    private val audit: AuthAudit,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val settings: AuthSettings,
) : ManageMyAccount {

    override suspend fun overview(userId: UUID): AccountOverview {
        val user = load(userId)
        return AccountOverview(user.id, user.email, user.displayName, user.roles, user.mfaEnabled, if (user.mfaEnabled) recovery.remaining(user.id) else 0)
    }

    override suspend fun changePassword(userId: UUID, sessionId: UUID, current: String, new: String, client: ClientInfo) {
        confirmPassword(userId, current, client)
        tx.inTransaction {
            val now = clock.instant()
            val user = load(userId)
            PasswordPolicy.validate(new, user.email)
            if (hasher.matches(new, user.passwordHash)) throw InvalidInputException("new password must differ from the current one")
            users.update(user.copy(passwordHash = hasher.hash(new), passwordChangedAt = now, updatedAt = now))
            sessions.revokeAll(userId, sessionId, "password_changed", now) // las demás sesiones se cierran
            audit.record(userId.toString(), "auth.password.changed", userId.toString(), AuditOutcome.SUCCESS, client)
        }
    }

    override suspend fun beginTwoFactor(userId: UUID, password: String, client: ClientInfo): TwoFactorSetup {
        confirmPassword(userId, password, client)
        return tx.inTransaction {
            val user = load(userId)
            if (user.mfaEnabled) throw ConflictException("two-factor authentication is already enabled")
            val secret = Totp.newSecret()
            users.update(user.copy(mfaSecretEnc = cipher.encrypt(secret), mfaConfirmedAt = null, mfaLastStep = null, updatedAt = clock.instant()))
            audit.record(userId.toString(), "auth.mfa.setup_started", userId.toString(), AuditOutcome.SUCCESS, client)
            TwoFactorSetup(secret, Totp.otpAuthUri(settings.totpIssuer, user.email, secret))
        }
    }

    override suspend fun confirmTwoFactor(userId: UUID, code: String, client: ClientInfo): List<String> = tx.inTransaction {
        val now = clock.instant()
        val user = load(userId)
        val enc = user.mfaSecretEnc?.takeIf { user.mfaConfirmedAt == null } ?: throw ConflictException("two-factor setup has not been started")
        val step = Totp.verify(cipher.decrypt(enc), code.trim(), now.epochSecond, null)
        if (step == null) {
            audit.record(userId.toString(), "auth.mfa.confirm", userId.toString(), AuditOutcome.DENIED, client)
            throw InvalidInputException("invalid code")
        }
        users.update(user.copy(mfaConfirmedAt = now, mfaLastStep = step, updatedAt = now))
        val codes = newCodes(userId)
        audit.record(userId.toString(), "auth.mfa.enabled", userId.toString(), AuditOutcome.SUCCESS, client)
        codes
    }

    override suspend fun disableTwoFactor(userId: UUID, password: String, client: ClientInfo) {
        confirmPassword(userId, password, client)
        tx.inTransaction {
            val user = load(userId)
            users.update(user.copy(mfaSecretEnc = null, mfaConfirmedAt = null, mfaLastStep = null, updatedAt = clock.instant()))
            recovery.deleteAll(userId)
            audit.record(userId.toString(), "auth.mfa.disabled", userId.toString(), AuditOutcome.SUCCESS, client)
        }
    }

    override suspend fun regenerateRecoveryCodes(userId: UUID, password: String, client: ClientInfo): List<String> {
        confirmPassword(userId, password, client)
        return tx.inTransaction {
            if (!load(userId).mfaEnabled) throw ConflictException("two-factor authentication is not enabled")
            val codes = newCodes(userId)
            audit.record(userId.toString(), "auth.mfa.recovery_codes_regenerated", userId.toString(), AuditOutcome.SUCCESS, client)
            codes
        }
    }

    override suspend fun sessions(userId: UUID): List<AdminSession> = sessions.listActive(userId, clock.instant())

    override suspend fun revokeSession(userId: UUID, sessionId: UUID, client: ClientInfo) = tx.inTransaction {
        // Anti-IDOR: revoke() filtra por (id, user_id); una sesión ajena no se toca.
        if (!sessions.revoke(sessionId, userId, "revoked_by_user", clock.instant())) throw NotFoundException("session not found")
        audit.record(userId.toString(), "auth.session.revoked", userId.toString(), AuditOutcome.SUCCESS, client, mapOf("sessionId" to sessionId.toString()))
    }

    override suspend fun logoutEverywhere(userId: UUID, keepSessionId: UUID?, client: ClientInfo) = tx.inTransaction {
        val n = sessions.revokeAll(userId, keepSessionId, "logout_everywhere", clock.instant())
        audit.record(userId.toString(), "auth.logout_everywhere", userId.toString(), AuditOutcome.SUCCESS, client, mapOf("revoked" to n.toString()))
    }

    /** Equivalente a password.confirm de Fortify. Cuenta como intento fallido (misma protección anti fuerza bruta). */
    private suspend fun confirmPassword(userId: UUID, password: String, client: ClientInfo) {
        val ok = tx.inTransaction {
            val now = clock.instant()
            val user = load(userId)
            if (user.isLocked(now)) return@inTransaction false
            if (hasher.matches(password, user.passwordHash)) true
            else {
                users.registerFailedLogin(user.id, settings.maxFailedAttempts, now.plus(settings.lockDuration), now)
                audit.record(userId.toString(), "auth.password.confirm", userId.toString(), AuditOutcome.DENIED, client)
                false
            }
        }
        if (!ok) throw ForbiddenOperationException("password confirmation failed")
    }

    private suspend fun newCodes(userId: UUID): List<String> {
        val codes = List(8) { OpaqueTokens.newRecoveryCode() }
        recovery.replaceAll(userId, codes.map { OpaqueTokens.hash(it) })
        return codes
    }

    private suspend fun load(id: UUID): AdminUser = users.findById(id) ?: throw NotFoundException("account not found")
}
