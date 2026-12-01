package org.stuvvion.management.tenantauth.application.service

import java.time.Clock
import kotlin.coroutines.cancellation.CancellationException
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.tenantauth.application.command.TenantClientInfo
import org.stuvvion.management.tenantauth.application.port.input.RecoverTenantPassword
import org.stuvvion.management.tenantauth.application.port.output.TenantMailer
import org.stuvvion.management.tenantauth.application.port.output.TenantPasswordHasher
import org.stuvvion.management.tenantauth.application.port.output.TenantSessionRepository
import org.stuvvion.management.tenantauth.application.port.output.TenantTokenRepository
import org.stuvvion.management.tenantauth.application.port.output.TenantUserRepository
import org.stuvvion.management.tenantauth.domain.model.TenantTokenPurpose
import org.stuvvion.management.tenantauth.domain.service.TenantOpaqueTokens
import org.stuvvion.management.tenantauth.domain.service.TenantPasswordPolicy

class TenantPasswordRecoveryService(
    private val users: TenantUserRepository,
    private val sessions: TenantSessionRepository,
    private val tokens: TenantTokenRepository,
    private val hasher: TenantPasswordHasher,
    private val mailer: TenantMailer,
    private val audit: TenantAuditor,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val settings: TenantAuthSettings,
) : RecoverTenantPassword {

    override suspend fun forgotPassword(email: String, client: TenantClientInfo) {
        val normalized = email.trim().lowercase()
        val issued = tx.inTransaction {
            val user = users.findByEmail(normalized)?.takeIf { it.enabled }
            audit.record(user?.id, user?.organizationId, "tenant.password.reset_requested", AuditOutcome.SUCCESS, client, mapOf("emailTag" to audit.emailTag(normalized)))
            user?.let {
                val now = clock.instant()
                tokens.invalidateAll(it.id, TenantTokenPurpose.RESET_PASSWORD)
                val token = TenantOpaqueTokens.newToken()
                tokens.insert(it.id, TenantTokenPurpose.RESET_PASSWORD, null, TenantOpaqueTokens.hash(token), now.plus(settings.resetTokenTtl), now)
                Triple(it.email, it.displayName, token)
            }
        }
        issued?.let { (to, name, token) ->
            try { mailer.sendPasswordReset(to, name, token) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
    }

    override suspend fun resetPassword(token: String, newPassword: String, client: TenantClientInfo) {
        tx.inTransaction {
            val now = clock.instant()
            val hash = TenantOpaqueTokens.hash(token)
            val purpose = listOf(TenantTokenPurpose.RESET_PASSWORD, TenantTokenPurpose.INVITE).firstOrNull { tokens.peek(hash, it, now) != null }
                ?: throw InvalidInputException("invalid or expired token")
            val userId = tokens.peek(hash, purpose, now) ?: throw InvalidInputException("invalid or expired token")
            val user = users.findById(userId)?.takeIf { it.enabled } ?: throw InvalidInputException("invalid or expired token")
            TenantPasswordPolicy.validate(newPassword, user.email)
            if (tokens.consume(hash, purpose, now) == null) throw InvalidInputException("invalid or expired token")
            // Recibir el enlace en su bandeja prueba el control del correo: también queda verificado.
            users.update(
                user.copy(
                    passwordHash = hasher.hash(newPassword), passwordChangedAt = now, failedAttempts = 0, lockedUntil = null,
                    emailVerifiedAt = user.emailVerifiedAt ?: now, updatedAt = now,
                ),
            )
            sessions.revokeAll(user.id, null, "password_reset", now)
            audit.record(user.id, user.organizationId, "tenant.password.reset", AuditOutcome.SUCCESS, client, mapOf("via" to purpose.name))
        }
    }
}
