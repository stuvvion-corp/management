package org.stuvvion.management.adminauth.application.service

import java.time.Clock
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.adminauth.application.command.ClientInfo
import org.stuvvion.management.adminauth.application.port.input.RecoverPassword
import org.stuvvion.management.adminauth.application.port.output.AdminSessionRepository
import org.stuvvion.management.adminauth.application.port.output.AdminUserRepository
import org.stuvvion.management.adminauth.application.port.output.AuthMailer
import org.stuvvion.management.adminauth.application.port.output.OneTimeTokenRepository
import org.stuvvion.management.adminauth.application.port.output.PasswordHasher
import org.stuvvion.management.adminauth.domain.model.TokenPurpose
import org.stuvvion.management.adminauth.domain.service.OpaqueTokens
import org.stuvvion.management.adminauth.domain.service.PasswordPolicy

class PasswordRecoveryService(
    private val users: AdminUserRepository,
    private val sessions: AdminSessionRepository,
    private val tokens: OneTimeTokenRepository,
    private val hasher: PasswordHasher,
    private val mailer: AuthMailer,
    private val audit: AuthAudit,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val settings: AuthSettings,
) : RecoverPassword {

    override suspend fun forgotPassword(email: String, client: ClientInfo) {
        val normalized = email.trim().lowercase()
        val issued = tx.inTransaction {
            val user = users.findByEmail(normalized)?.takeIf { it.enabled }
            audit.record(user?.id?.toString(), "auth.password.reset_requested", user?.id?.toString(), AuditOutcome.SUCCESS, client, mapOf("emailTag" to audit.emailTag(normalized)))
            user?.let {
                val now = clock.instant()
                tokens.invalidateAll(it.id, TokenPurpose.RESET_PASSWORD)
                val token = OpaqueTokens.newToken()
                tokens.insert(it.id, TokenPurpose.RESET_PASSWORD, OpaqueTokens.hash(token), now.plus(settings.resetTokenTtl), now)
                Triple(it.email, it.displayName, token)
            }
        }
        // Fuera de la transacción; un fallo de correo no debe revelar si la cuenta existe.
        issued?.let { (to, name, token) ->
            try { mailer.sendPasswordReset(to, name, token) } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (_: Exception) { }
        }
    }

    override suspend fun resetPassword(token: String, newPassword: String, client: ClientInfo) = tx.inTransaction {
        val now = clock.instant()
        val hash = OpaqueTokens.hash(token)
        val purpose = listOf(TokenPurpose.RESET_PASSWORD, TokenPurpose.INVITE).firstOrNull { tokens.peek(hash, it, now) != null }
            ?: throw InvalidInputException("invalid or expired token")
        val userId = tokens.peek(hash, purpose, now) ?: throw InvalidInputException("invalid or expired token")
        val user = users.findById(userId)?.takeIf { it.enabled } ?: throw InvalidInputException("invalid or expired token")
        PasswordPolicy.validate(newPassword, user.email)
        if (tokens.consume(hash, purpose, now) == null) throw InvalidInputException("invalid or expired token")
        users.update(user.copy(passwordHash = hasher.hash(newPassword), passwordChangedAt = now, failedAttempts = 0, lockedUntil = null, updatedAt = now))
        sessions.revokeAll(user.id, null, "password_reset", now)
        audit.record(user.id.toString(), "auth.password.reset", user.id.toString(), AuditOutcome.SUCCESS, client, mapOf("via" to purpose.name))
    }
}
