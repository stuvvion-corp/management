package org.stuvvion.management.config

import java.security.SecureRandom
import java.time.Clock
import java.time.Duration
import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.ApplicationRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.mail.javamail.JavaMailSenderImpl
import org.springframework.r2dbc.core.DatabaseClient
import org.stuvvion.management.approvals.api.ApprovalApi
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.shared.application.DistributedLock
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.adminauth.adapter.output.mail.DisabledAuthMailer
import org.stuvvion.management.adminauth.adapter.output.mail.SmtpAuthMailer
import org.stuvvion.management.adminauth.adapter.output.persistence.R2dbcAdminSessionRepository
import org.stuvvion.management.adminauth.adapter.output.persistence.R2dbcAdminUserRepository
import org.stuvvion.management.adminauth.adapter.output.persistence.R2dbcOneTimeTokenRepository
import org.stuvvion.management.adminauth.adapter.output.persistence.R2dbcRecoveryCodeRepository
import org.stuvvion.management.adminauth.adapter.output.security.AesGcmSecretCipher
import org.stuvvion.management.adminauth.adapter.output.security.BCryptPasswordHasher
import org.stuvvion.management.adminauth.adapter.output.security.JwtKeys
import org.stuvvion.management.adminauth.api.PlatformAdminLookup
import org.stuvvion.management.adminauth.adapter.output.persistence.R2dbcPlatformAdminLookup
import org.stuvvion.management.adminauth.adapter.output.security.NimbusAccessTokenIssuer
import org.stuvvion.management.adminauth.application.port.output.AccessTokenIssuer
import org.stuvvion.management.adminauth.application.port.output.AdminSessionRepository
import org.stuvvion.management.adminauth.application.port.output.AdminUserRepository
import org.stuvvion.management.adminauth.application.port.output.AuthMailer
import org.stuvvion.management.adminauth.application.port.output.OneTimeTokenRepository
import org.stuvvion.management.adminauth.application.port.output.PasswordHasher
import org.stuvvion.management.adminauth.application.port.output.RecoveryCodeRepository
import org.stuvvion.management.adminauth.application.port.output.SecretCipher
import org.stuvvion.management.adminauth.application.service.AccountService
import org.stuvvion.management.adminauth.application.service.AdminDirectoryService
import org.stuvvion.management.adminauth.adapter.input.scheduler.AuthRetentionScheduler
import org.stuvvion.management.adminauth.application.service.AuthAudit
import org.stuvvion.management.adminauth.application.service.AuthRetentionService
import org.stuvvion.management.adminauth.application.service.AuthSettings
import org.stuvvion.management.adminauth.application.service.AuthenticationService
import org.stuvvion.management.adminauth.application.service.FirstAdminProvisioner
import org.stuvvion.management.adminauth.application.service.PasswordRecoveryService

/** Autenticación propia de administradores (login, MFA, recuperación, sesiones). Sin proveedor externo de identidad. */
@Configuration
class AdminAuthWiringConfig {
    private val log = LoggerFactory.getLogger(AdminAuthWiringConfig::class.java)

    @Bean fun adminUserRepository(db: DatabaseClient): AdminUserRepository = R2dbcAdminUserRepository(db)
    @Bean fun platformAdminLookup(db: DatabaseClient): PlatformAdminLookup = R2dbcPlatformAdminLookup(db)
    @Bean fun adminSessionRepository(db: DatabaseClient): AdminSessionRepository = R2dbcAdminSessionRepository(db)
    @Bean fun oneTimeTokenRepository(db: DatabaseClient): OneTimeTokenRepository = R2dbcOneTimeTokenRepository(db)
    @Bean fun recoveryCodeRepository(db: DatabaseClient): RecoveryCodeRepository = R2dbcRecoveryCodeRepository(db)
    @Bean fun adminPasswordHasher(): PasswordHasher = BCryptPasswordHasher()

    @Bean
    fun adminSecretCipher(@Value("\${management.adminauth.mfa-encryption-key:}") key: String): SecretCipher {
        if (key.isBlank()) log.warn("ADMIN_MFA_ENCRYPTION_KEY vacío: se usa una clave efímera. Solo desarrollo; los secretos TOTP se perderían al reiniciar.")
        return AesGcmSecretCipher(key.ifBlank { Base64.getEncoder().encodeToString(ByteArray(32).also(SecureRandom()::nextBytes)) })
    }

    @Bean
    fun adminJwtKeys(@Value("\${management.adminauth.jwt.private-key-pem:}") pem: String, @Value("\${management.adminauth.jwt.key-id:admin-1}") kid: String): JwtKeys =
        if (pem.isBlank()) {
            log.warn("ADMIN_JWT_PRIVATE_KEY vacío: clave RSA efímera. Solo desarrollo; no usar con varias instancias.")
            JwtKeys.ephemeral()
        } else JwtKeys.fromPkcs8Pem(kid, pem)

    @Bean
    fun adminAccessTokenIssuer(
        keys: JwtKeys, clock: Clock,
        @Value("\${management.adminauth.issuer:stuvvion-management-admin}") issuer: String,
        @Value("\${management.security.jwt.audience}") audience: String,
        @Value("\${management.adminauth.access-ttl-seconds:900}") ttl: Long,
    ): AccessTokenIssuer = NimbusAccessTokenIssuer(keys, issuer, audience, ttl, clock)

    @Bean
    fun authMailer(
        @Value("\${management.adminauth.smtp.host:}") host: String,
        @Value("\${management.adminauth.smtp.port:587}") port: Int,
        @Value("\${management.adminauth.smtp.username:}") user: String,
        @Value("\${management.adminauth.smtp.password:}") pass: String,
        @Value("\${management.adminauth.mail-from:no-reply@localhost}") from: String,
        @Value("\${management.adminauth.app-url:http://localhost:3000}") appUrl: String,
    ): AuthMailer {
        if (host.isBlank()) return DisabledAuthMailer()
        val sender = JavaMailSenderImpl().apply {
            this.host = host; this.port = port
            if (user.isNotBlank()) { username = user; password = pass }
            javaMailProperties["mail.smtp.auth"] = user.isNotBlank().toString()
            javaMailProperties["mail.smtp.starttls.enable"] = "true"
            javaMailProperties["mail.smtp.connectiontimeout"] = "5000"
            javaMailProperties["mail.smtp.timeout"] = "10000"
        }
        return SmtpAuthMailer(sender, from, appUrl.trimEnd('/'))
    }

    @Bean
    fun authSettings(
        @Value("\${management.adminauth.max-failed-attempts:5}") maxFailed: Int,
        @Value("\${management.adminauth.lock-minutes:15}") lockMinutes: Long,
        @Value("\${management.adminauth.refresh-ttl-days:7}") refreshDays: Long,
    ) = AuthSettings(maxFailedAttempts = maxFailed, lockDuration = Duration.ofMinutes(lockMinutes), refreshTtl = Duration.ofDays(refreshDays))

    @Bean
    fun authRetentionService(sessions: AdminSessionRepository, tokens: OneTimeTokenRepository, clock: Clock) = AuthRetentionService(sessions, tokens, clock)

    @Bean
    fun authRetentionScheduler(service: AuthRetentionService, lock: DistributedLock) = AuthRetentionScheduler(service, lock)

    @Bean fun authAudit(audit: AuditRecorder) = AuthAudit(audit)

    @Bean
    fun authenticationService(
        users: AdminUserRepository, sessions: AdminSessionRepository, tokens: OneTimeTokenRepository, recovery: RecoveryCodeRepository,
        hasher: PasswordHasher, cipher: SecretCipher, issuer: AccessTokenIssuer, audit: AuthAudit, tx: TransactionRunner, clock: Clock, settings: AuthSettings,
    ) = AuthenticationService(users, sessions, tokens, recovery, hasher, cipher, issuer, audit, tx, clock, settings)

    @Bean
    fun passwordRecoveryService(
        users: AdminUserRepository, sessions: AdminSessionRepository, tokens: OneTimeTokenRepository, hasher: PasswordHasher,
        mailer: AuthMailer, audit: AuthAudit, tx: TransactionRunner, clock: Clock, settings: AuthSettings,
    ) = PasswordRecoveryService(users, sessions, tokens, hasher, mailer, audit, tx, clock, settings)

    @Bean
    fun accountService(
        users: AdminUserRepository, sessions: AdminSessionRepository, recovery: RecoveryCodeRepository, hasher: PasswordHasher,
        cipher: SecretCipher, audit: AuthAudit, tx: TransactionRunner, clock: Clock, settings: AuthSettings,
    ) = AccountService(users, sessions, recovery, hasher, cipher, audit, tx, clock, settings)

    @Bean
    fun adminDirectoryService(
        users: AdminUserRepository, sessions: AdminSessionRepository, tokens: OneTimeTokenRepository, recovery: RecoveryCodeRepository,
        approvals: ApprovalApi, mailer: AuthMailer, audit: AuthAudit, tx: TransactionRunner, clock: Clock, settings: AuthSettings,
    ) = AdminDirectoryService(users, sessions, tokens, recovery, approvals, mailer, audit, tx, clock, settings)

    @Bean
    fun firstAdminProvisioner(users: AdminUserRepository, hasher: PasswordHasher, audit: AuthAudit, tx: TransactionRunner, clock: Clock) =
        FirstAdminProvisioner(users, hasher, audit, tx, clock)

    /** Solo actúa si no hay ningún administrador y se definieron BOOTSTRAP_ADMIN_EMAIL/PASSWORD. Quite esas variables después del primer arranque. */
    @Bean
    fun bootstrapFirstAdmin(
        provisioner: FirstAdminProvisioner,
        @Value("\${management.adminauth.bootstrap.email:}") email: String,
        @Value("\${management.adminauth.bootstrap.password:}") password: String,
    ) = ApplicationRunner {
        if (email.isNotBlank() && password.isNotBlank() && runBlocking { provisioner.ensure(email, password) })
            log.warn("Primer administrador creado ({}). Quite BOOTSTRAP_ADMIN_* del entorno y active el 2FA.", email.substringBefore('@').take(2) + "***")
    }

    /** Optional: MANAGEMENT_SUPERADMIN_EMAIL promotes that existing administrator to super admin at startup (idempotent). */
    @Bean
    fun promoteSuperAdmin(
        provisioner: FirstAdminProvisioner,
        @Value("\${management.adminauth.bootstrap.superadmin-email:}") email: String,
    ) = ApplicationRunner {
        if (email.isNotBlank() && runBlocking { provisioner.promoteToSuperAdmin(email) }) log.warn("Administrator promoted to super admin.")
    }
}
