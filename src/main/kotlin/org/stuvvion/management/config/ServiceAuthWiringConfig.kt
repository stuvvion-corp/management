package org.stuvvion.management.config

import java.time.Clock
import java.time.Duration
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.r2dbc.core.DatabaseClient
import org.stuvvion.management.adminauth.adapter.output.security.JwtKeys
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.serviceauth.adapter.output.persistence.R2dbcServiceAccountRepository
import org.stuvvion.management.organizations.api.OrganizationLookup
import org.stuvvion.management.serviceauth.adapter.output.security.NimbusOrganizationTokens
import org.stuvvion.management.serviceauth.adapter.output.security.NimbusServiceTokenIssuer
import org.stuvvion.management.serviceauth.application.port.input.IssueOrganizationToken
import org.stuvvion.management.serviceauth.application.service.OrganizationTokenService
//import org.stuvvion.management.serviceauth.application.port.input.IssueServiceToken
//import org.stuvvion.management.serviceauth.application.port.input.ManageServiceAccounts
import org.stuvvion.management.serviceauth.application.port.output.ServiceAccountRepository
import org.stuvvion.management.serviceauth.application.port.output.ServiceTokenIssuer
import org.stuvvion.management.serviceauth.application.service.ServiceAuthService

/** Service accounts of first-party apps (OAuth2 client_credentials issued by Management). No external identity provider. */
@Configuration
class ServiceAuthWiringConfig {
    @Bean fun serviceAccountRepository(db: DatabaseClient): ServiceAccountRepository = R2dbcServiceAccountRepository(db)

    @Bean
    fun serviceTokenIssuer(
        keys: JwtKeys, clock: Clock,
        @Value("\${management.serviceauth.issuer:stuvvion-management-service}") issuer: String,
        @Value("\${management.security.jwt.audience}") audience: String,
        @Value("\${management.serviceauth.access-ttl-seconds:300}") ttl: Long,
    ): ServiceTokenIssuer = NimbusServiceTokenIssuer(keys, issuer, audience, ttl, clock)

    @Bean
    fun serviceAuthService(
        accounts: ServiceAccountRepository, issuer: ServiceTokenIssuer, audit: AuditRecorder, clock: Clock,
        @Value("\${management.serviceauth.max-failed-attempts:10}") maxFailed: Int,
        @Value("\${management.serviceauth.lock-minutes:15}") lockMinutes: Long,
    ): ServiceAuthService = ServiceAuthService(accounts, issuer, audit, clock, maxFailed, Duration.ofMinutes(lockMinutes))

    @Bean
    fun organizationTokenService(
        keys: JwtKeys, organizations: OrganizationLookup, audit: AuditRecorder, clock: Clock,
        @Value("\${management.serviceauth.issuer:stuvvion-management-service}") issuer: String,
        @Value("\${management.security.jwt.audience}") audience: String,
    ): IssueOrganizationToken = OrganizationTokenService(NimbusOrganizationTokens(keys, issuer, audience, "management", clock), organizations, audit)

//    @Bean fun issueServiceToken(service: ServiceAuthService): IssueServiceToken = service
//    @Bean fun manageServiceAccounts(service: ServiceAuthService): ManageServiceAccounts = service
}