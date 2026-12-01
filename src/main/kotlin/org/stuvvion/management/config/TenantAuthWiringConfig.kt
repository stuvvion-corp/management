package org.stuvvion.management.config

import java.time.Clock
import java.time.Duration
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.mail.javamail.JavaMailSenderImpl
import org.springframework.r2dbc.core.DatabaseClient
import org.stuvvion.management.adminauth.adapter.output.security.JwtKeys
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.catalog.api.ApplicationDirectory
import org.stuvvion.management.catalog.application.service.CatalogService
import org.stuvvion.management.entitlements.adapter.output.persistence.R2dbcSubscriptionRepository
import org.stuvvion.management.entitlements.api.TenantSubscriptionsApi
import org.stuvvion.management.entitlements.application.service.EntitlementService
import org.stuvvion.management.entitlements.application.service.TenantSubscriptionsService
import org.stuvvion.management.organizations.api.OrganizationProvisioner
import org.stuvvion.management.organizations.application.service.OrganizationService
import org.stuvvion.management.plans.api.PlanCatalogApi
import org.stuvvion.management.plans.api.PlanPricingApi
import org.stuvvion.management.shared.application.DistributedLock
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.tenantauth.adapter.input.scheduler.TenantRetentionScheduler
import org.stuvvion.management.tenantauth.adapter.output.mail.DisabledTenantMailer
import org.stuvvion.management.tenantauth.adapter.output.mail.SmtpTenantMailer
import org.stuvvion.management.tenantauth.adapter.output.persistence.R2dbcTenantSessionRepository
import org.stuvvion.management.tenantauth.adapter.output.persistence.R2dbcTenantTokenRepository
import org.stuvvion.management.tenantauth.adapter.output.persistence.R2dbcTenantUserRepository
import org.stuvvion.management.tenantauth.adapter.output.security.BCryptTenantPasswordHasher
import org.stuvvion.management.tenantauth.adapter.output.security.NimbusTenantAccessTokenIssuer
import org.stuvvion.management.tenantauth.adapter.output.security.RsaPublicKeySource
import org.stuvvion.management.tenantauth.application.port.input.TokenKeyDirectory
import org.stuvvion.management.tenantauth.application.port.output.PublicKeySource
import org.stuvvion.management.tenantauth.application.service.TokenKeyDirectoryService
import org.stuvvion.management.tenantauth.application.port.output.TenantAccessTokenIssuer
import org.stuvvion.management.tenantauth.application.port.output.TenantMailer
import org.stuvvion.management.tenantauth.application.port.output.TenantPasswordHasher
import org.stuvvion.management.tenantauth.application.port.output.TenantSessionRepository
import org.stuvvion.management.tenantauth.application.port.output.TenantTokenRepository
import org.stuvvion.management.tenantauth.application.port.output.TenantUserRepository
import org.stuvvion.management.tenantauth.application.service.TenantAccountService
import org.stuvvion.management.tenantauth.application.service.TenantAppAccessService
import org.stuvvion.management.tenantauth.application.service.TenantAuditor
import org.stuvvion.management.tenantauth.application.service.TenantAuthSettings
import org.stuvvion.management.tenantauth.application.service.TenantAuthenticationService
import org.stuvvion.management.tenantauth.application.service.TenantPasswordRecoveryService
import org.stuvvion.management.tenantauth.application.service.TenantRegistrationService
import org.stuvvion.management.tenantauth.application.service.TenantRetentionService

/**
 * Autenticación de CLIENTES (organizaciones que contratan StuvGraph, StuvCommerce…) y acceso a sus apps.
 * Comparte el par de claves RSA con los administradores pero firma con otro `iss`; ningún proveedor externo de identidad.
 */
@Configuration
class TenantAuthWiringConfig {
    private val log = LoggerFactory.getLogger(TenantAuthWiringConfig::class.java)

    @Bean fun tenantUserRepository(db: DatabaseClient): TenantUserRepository = R2dbcTenantUserRepository(db)
    @Bean fun tenantSessionRepository(db: DatabaseClient): TenantSessionRepository = R2dbcTenantSessionRepository(db)
    @Bean fun tenantTokenRepository(db: DatabaseClient): TenantTokenRepository = R2dbcTenantTokenRepository(db)
    @Bean fun tenantPasswordHasher(): TenantPasswordHasher = BCryptTenantPasswordHasher()
    @Bean fun publicKeySource(keys: JwtKeys): PublicKeySource = RsaPublicKeySource(keys)
    @Bean fun tokenKeyDirectory(source: PublicKeySource): TokenKeyDirectory = TokenKeyDirectoryService(source)

    @Bean
    fun tenantAccessTokenIssuer(
        keys: JwtKeys, clock: Clock,
        @Value("\${management.tenantauth.issuer:stuvvion-management-tenant}") issuer: String,
        @Value("\${management.security.jwt.audience}") audience: String,
        @Value("\${management.tenantauth.access-ttl-seconds:900}") ttl: Long,
    ): TenantAccessTokenIssuer = NimbusTenantAccessTokenIssuer(keys, issuer, audience, ttl, clock)

    @Bean
    fun tenantMailer(
        @Value("\${management.adminauth.smtp.host:}") host: String,
        @Value("\${management.adminauth.smtp.port:587}") port: Int,
        @Value("\${management.adminauth.smtp.username:}") user: String,
        @Value("\${management.adminauth.smtp.password:}") pass: String,
        @Value("\${management.tenantauth.mail-from:no-reply@localhost}") from: String,
        @Value("\${management.tenantauth.portal-url:http://localhost:3100}") portalUrl: String,
    ): TenantMailer {
        if (host.isBlank()) return DisabledTenantMailer()
        val sender = JavaMailSenderImpl().apply {
            this.host = host; this.port = port
            if (user.isNotBlank()) { username = user; password = pass }
            javaMailProperties["mail.smtp.auth"] = user.isNotBlank().toString()
            javaMailProperties["mail.smtp.starttls.enable"] = "true"
            javaMailProperties["mail.smtp.connectiontimeout"] = "5000"
            javaMailProperties["mail.smtp.timeout"] = "10000"
        }
        return SmtpTenantMailer(sender, from, portalUrl.trimEnd('/'))
    }

    @Bean
    fun tenantAuthSettings(
        @Value("\${management.tenantauth.max-failed-attempts:5}") maxFailed: Int,
        @Value("\${management.tenantauth.lock-minutes:15}") lockMinutes: Long,
        @Value("\${management.tenantauth.refresh-ttl-days:7}") refreshDays: Long,
        @Value("\${management.tenantauth.self-service-trial-days:14}") trialDays: Int,
        @Value("\${management.tenantauth.launch.stuvgraph-url:}") stuvgraphUrl: String,
        @Value("\${management.tenantauth.launch.stuvcommerce-url:}") stuvcommerceUrl: String,
    ): TenantAuthSettings {
        val launch = mapOf("stuvgraph" to stuvgraphUrl, "stuvcommerce" to stuvcommerceUrl).filterValues { it.isNotBlank() }
        if (launch.isEmpty()) log.warn("Ninguna URL de acceso a apps configurada (TENANT_LAUNCH_STUVGRAPH_URL / TENANT_LAUNCH_STUVCOMMERCE_URL): los clientes no podrán abrir sus apps.")
        return TenantAuthSettings(
            maxFailedAttempts = maxFailed, lockDuration = Duration.ofMinutes(lockMinutes), refreshTtl = Duration.ofDays(refreshDays),
            selfServiceTrialDays = trialDays, appLaunchUrls = launch,
        )
    }

    @Bean fun tenantAuditor(audit: AuditRecorder) = TenantAuditor(audit)

//    @Bean fun organizationProvisioner(organizations: OrganizationService): OrganizationProvisioner = organizations
//    @Bean fun applicationDirectory(catalog: CatalogService): ApplicationDirectory = catalog

    @Bean
    fun tenantSubscriptionsApi(
        db: DatabaseClient, assign: EntitlementService, plans: PlanCatalogApi, pricing: PlanPricingApi, clock: Clock,
    ): TenantSubscriptionsApi = TenantSubscriptionsService(R2dbcSubscriptionRepository(db), assign, plans, pricing, clock)

    @Bean
    fun tenantRegistrationService(
        users: TenantUserRepository, tokens: TenantTokenRepository, hasher: TenantPasswordHasher, mailer: TenantMailer,
        organizations: OrganizationProvisioner, audit: TenantAuditor, tx: TransactionRunner, clock: Clock, settings: TenantAuthSettings,
    ) = TenantRegistrationService(users, tokens, hasher, mailer, organizations, audit, tx, clock, settings)

    @Bean
    fun tenantAuthenticationService(
        users: TenantUserRepository, sessions: TenantSessionRepository, hasher: TenantPasswordHasher, issuer: TenantAccessTokenIssuer,
        organizations: OrganizationProvisioner, audit: TenantAuditor, tx: TransactionRunner, clock: Clock, settings: TenantAuthSettings,
    ) = TenantAuthenticationService(users, sessions, hasher, issuer, organizations, audit, tx, clock, settings)

    @Bean
    fun tenantPasswordRecoveryService(
        users: TenantUserRepository, sessions: TenantSessionRepository, tokens: TenantTokenRepository, hasher: TenantPasswordHasher,
        mailer: TenantMailer, audit: TenantAuditor, tx: TransactionRunner, clock: Clock, settings: TenantAuthSettings,
    ) = TenantPasswordRecoveryService(users, sessions, tokens, hasher, mailer, audit, tx, clock, settings)

    @Bean
    fun tenantAccountService(
        users: TenantUserRepository, sessions: TenantSessionRepository, tokens: TenantTokenRepository, hasher: TenantPasswordHasher,
        mailer: TenantMailer, organizations: OrganizationProvisioner, audit: TenantAuditor, tx: TransactionRunner, clock: Clock, settings: TenantAuthSettings,
    ) = TenantAccountService(users, sessions, tokens, hasher, mailer, organizations, audit, tx, clock, settings)

    @Bean
    fun tenantAppAccessService(
        users: TenantUserRepository, tokens: TenantTokenRepository, applications: ApplicationDirectory, subscriptions: TenantSubscriptionsApi,
        organizations: OrganizationProvisioner, audit: TenantAuditor, tx: TransactionRunner, clock: Clock, settings: TenantAuthSettings,
    ) = TenantAppAccessService(users, tokens, applications, subscriptions, organizations, audit, tx, clock, settings)

    @Bean
    fun tenantRetentionService(sessions: TenantSessionRepository, tokens: TenantTokenRepository, clock: Clock) = TenantRetentionService(sessions, tokens, clock)

    @Bean
    fun tenantRetentionScheduler(service: TenantRetentionService, lock: DistributedLock) = TenantRetentionScheduler(service, lock)
}