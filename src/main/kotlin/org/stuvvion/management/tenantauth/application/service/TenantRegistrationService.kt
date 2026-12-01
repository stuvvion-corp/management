package org.stuvvion.management.tenantauth.application.service

import java.time.Clock
import kotlin.coroutines.cancellation.CancellationException
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.organizations.api.OrganizationProvisioner
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.tenantauth.application.command.RegisterTenantCommand
import org.stuvvion.management.tenantauth.application.command.TenantClientInfo
import org.stuvvion.management.tenantauth.application.port.input.RegisterTenant
import org.stuvvion.management.tenantauth.application.port.output.TenantMailer
import org.stuvvion.management.tenantauth.application.port.output.TenantPasswordHasher
import org.stuvvion.management.tenantauth.application.port.output.TenantTokenRepository
import org.stuvvion.management.tenantauth.application.port.output.TenantUserRepository
import org.stuvvion.management.tenantauth.domain.model.TenantRole
import org.stuvvion.management.tenantauth.domain.model.TenantTokenPurpose
import org.stuvvion.management.tenantauth.domain.model.TenantUser
import org.stuvvion.management.tenantauth.domain.service.TenantOpaqueTokens
import org.stuvvion.management.tenantauth.domain.service.TenantPasswordPolicy

/** Alta de un cliente: crea su organización (tenant) y su usuario OWNER. El correo debe verificarse antes de contratar o abrir apps. */
class TenantRegistrationService(
    private val users: TenantUserRepository,
    private val tokens: TenantTokenRepository,
    private val hasher: TenantPasswordHasher,
    private val mailer: TenantMailer,
    private val organizations: OrganizationProvisioner,
    private val audit: TenantAuditor,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val settings: TenantAuthSettings,
) : RegisterTenant {

    override suspend fun register(command: RegisterTenantCommand, client: TenantClientInfo) {
        val email = command.email.trim().lowercase()
        validate(command, email)
        val now = clock.instant()
        val passwordHash = hasher.hash(command.password) // antes de consultar: iguala tiempos entre correo nuevo y existente
        val issued = tx.inTransaction {
            if (users.findByEmail(email) != null) {
                audit.record(null, null, "tenant.register", AuditOutcome.DENIED, client, mapOf("reason" to "email_exists", "emailTag" to audit.emailTag(email)))
                return@inTransaction null
            }
            val userId = Uuid7.next(now)
            val org = organizations.createForCustomer(command.organizationName, "tenant-user:$userId", client.correlationId)
            val user = TenantUser(
                id = userId, organizationId = org.id, email = email, displayName = command.displayName.trim(), passwordHash = passwordHash,
                role = TenantRole.OWNER, enabled = true, emailVerifiedAt = null, termsAcceptedAt = now, failedAttempts = 0, lockedUntil = null,
                passwordChangedAt = now, lastLoginAt = null, createdAt = now, updatedAt = now,
            )
            users.insert(user)
            val token = TenantOpaqueTokens.newToken()
            tokens.insert(user.id, TenantTokenPurpose.VERIFY_EMAIL, null, TenantOpaqueTokens.hash(token), now.plus(settings.verifyTokenTtl), now)
            audit.record(user.id, org.id, "tenant.register", AuditOutcome.SUCCESS, client, mapOf("emailTag" to audit.emailTag(email)))
            Triple(user.email, user.displayName, token)
        }
        // Fuera de la transacción; un fallo de correo no debe revelar nada ni deshacer el alta (hay "reenviar verificación").
        issued?.let { (to, name, token) -> safely { mailer.sendEmailVerification(to, name, token) } }
    }

    override suspend fun verifyEmail(token: String, client: TenantClientInfo): Boolean = tx.inTransaction {
        val now = clock.instant()
        val userId = tokens.consume(TenantOpaqueTokens.hash(token), TenantTokenPurpose.VERIFY_EMAIL, now) ?: return@inTransaction false
        val user = users.findById(userId) ?: return@inTransaction false
        if (!user.emailVerified) users.update(user.copy(emailVerifiedAt = now, updatedAt = now))
        audit.record(user.id, user.organizationId, "tenant.email.verified", AuditOutcome.SUCCESS, client)
        true
    }

    override suspend fun resendVerification(email: String, client: TenantClientInfo) {
        val normalized = email.trim().lowercase()
        val issued = tx.inTransaction {
            val user = users.findByEmail(normalized)?.takeIf { it.enabled && !it.emailVerified }
            user?.let {
                val now = clock.instant()
                tokens.invalidateAll(it.id, TenantTokenPurpose.VERIFY_EMAIL)
                val token = TenantOpaqueTokens.newToken()
                tokens.insert(it.id, TenantTokenPurpose.VERIFY_EMAIL, null, TenantOpaqueTokens.hash(token), now.plus(settings.verifyTokenTtl), now)
                audit.record(it.id, it.organizationId, "tenant.email.verification_resent", AuditOutcome.SUCCESS, client)
                Triple(it.email, it.displayName, token)
            }
        }
        issued?.let { (to, name, token) -> safely { mailer.sendEmailVerification(to, name, token) } }
    }

    private fun validate(command: RegisterTenantCommand, email: String) {
        if (!command.acceptTerms) throw InvalidInputException("the terms and privacy policy must be accepted")
        if (email.length > 254 || !EMAIL.matches(email)) throw InvalidInputException("invalid email")
        val name = command.displayName.trim()
        if (name.isEmpty() || name.length > 120 || name.any { it.isISOControl() }) throw InvalidInputException("displayName must be 1-120 characters")
        TenantPasswordPolicy.validate(command.password, email)
    }

    private suspend fun safely(block: suspend () -> Unit) {
        try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { }
    }

    private companion object {
        val EMAIL = Regex("^[^@\\s]+@[^@\\s]+$")
    }
}
