package org.stuvvion.management.config

import org.stuvvion.management.shared.application.DistributedLock
import java.nio.file.Path
import java.time.Clock
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.web.reactive.function.client.WebClient
import org.stuvvion.management.approvals.adapter.input.scheduler.ApprovalExpiryScheduler
import org.stuvvion.management.approvals.adapter.output.persistence.R2dbcApprovalRepository
import org.stuvvion.management.approvals.application.service.ApprovalService
import org.stuvvion.management.audit.application.service.AuditService
import org.stuvvion.management.entitlements.api.EffectiveGrantsApi
import org.stuvvion.management.impersonation.adapter.input.scheduler.ImpersonationExpiryScheduler
import org.stuvvion.management.impersonation.adapter.output.access.CompositeProtectedPrincipalGuard
import org.stuvvion.management.impersonation.adapter.output.access.ConfigProtectedPrincipalGuard
import org.stuvvion.management.adminauth.api.PlatformAdminLookup
import org.stuvvion.management.impersonation.adapter.output.access.AdminDirectoryProtectedPrincipalGuard
import org.stuvvion.management.impersonation.application.port.output.ProtectedPrincipalGuard
import org.stuvvion.management.impersonation.adapter.output.persistence.R2dbcImpersonationRepository
import org.stuvvion.management.impersonation.application.service.ImpersonationService
import org.stuvvion.management.incidents.adapter.output.persistence.R2dbcIncidentRepository
import org.stuvvion.management.incidents.application.service.IncidentService
import org.stuvvion.management.integrations.adapter.output.access.ManualPaymentAuthorizer
import org.stuvvion.management.integrations.adapter.output.persistence.R2dbcChargeableInstallReader
import org.stuvvion.management.integrations.adapter.output.persistence.R2dbcInstallEventStore
import org.stuvvion.management.integrations.adapter.output.persistence.R2dbcInstallRepository
import org.stuvvion.management.integrations.adapter.output.persistence.R2dbcIntegrationRepository
import org.stuvvion.management.integrations.application.port.output.PaymentAuthorizer
import org.stuvvion.management.integrations.api.IntegrationChargesApi
import org.stuvvion.management.integrations.application.service.IntegrationChargesService
import org.stuvvion.management.integrations.application.service.IntegrationService
import org.stuvvion.management.notifications.adapter.input.scheduler.NotificationDispatchScheduler
import org.stuvvion.management.notifications.adapter.output.persistence.R2dbcDeviceRepository
import org.stuvvion.management.notifications.adapter.output.persistence.R2dbcNotificationOutbox
import org.stuvvion.management.notifications.adapter.output.push.FcmAccessTokenProvider
import org.stuvvion.management.notifications.adapter.output.push.FcmPushGateway
import org.stuvvion.management.notifications.adapter.output.push.LoggingPushGateway
import org.stuvvion.management.notifications.application.port.output.PushGateway
import org.stuvvion.management.notifications.application.service.NotificationService
import org.stuvvion.management.organizations.application.service.OrganizationService
import org.stuvvion.management.shared.application.port.output.TransactionRunner

/** Cableado de los contextos operativos: aprobaciones, impersonación, incidentes, notificaciones e integraciones. */
@Configuration
class PlatformOpsWiringConfig {

    // --- approvals ---
    @Bean fun approvalStore(db: DatabaseClient) = R2dbcApprovalRepository(db)

    @Bean
    fun approvalService(store: R2dbcApprovalRepository, audit: AuditService, tx: TransactionRunner, clock: Clock) =
        ApprovalService(store, store, audit, tx, clock)

    @Bean
    @ConditionalOnProperty(name = ["management.approvals.expiry-enabled"], havingValue = "true", matchIfMissing = true)
    fun approvalExpiryScheduler(service: ApprovalService, lock: DistributedLock) = ApprovalExpiryScheduler(service, lock)

    // --- impersonation ---
    @Bean fun impersonationStore(db: DatabaseClient) = R2dbcImpersonationRepository(db)

    /** Fixed list plus every account of the platform-admin directory (fail-closed). */
    @Bean
    fun protectedPrincipalGuard(
        admins: PlatformAdminLookup,
        @Value("\${management.impersonation.protected-subjects:}") protectedSubjects: List<String>,
    ): ProtectedPrincipalGuard = CompositeProtectedPrincipalGuard(
        listOf(
            ConfigProtectedPrincipalGuard(protectedSubjects.map { it.trim() }.filter { it.isNotEmpty() }.toSet()),
            AdminDirectoryProtectedPrincipalGuard(admins),
        ),
    )

    @Bean
    fun impersonationService(
        store: R2dbcImpersonationRepository,
        organizations: OrganizationService,
        approvals: ApprovalService,
        audit: AuditService,
        tx: TransactionRunner,
        clock: Clock,
        guard: ProtectedPrincipalGuard,
        @Value("\${management.impersonation.require-approval:false}") requireApproval: Boolean,
    ) = ImpersonationService(store, store, guard, organizations, approvals, requireApproval, audit, tx, clock)

    @Bean
    @ConditionalOnProperty(name = ["management.impersonation.expiry-enabled"], havingValue = "true", matchIfMissing = true)
    fun impersonationExpiryScheduler(service: ImpersonationService, lock: DistributedLock) = ImpersonationExpiryScheduler(service, lock)

    // --- notifications ---
    @Bean
    fun pushGateway(
        @Value("\${management.push.provider:log}") provider: String,
        @Value("\${management.push.fcm.service-account-file:}") serviceAccountFile: String,
        clock: Clock,
    ): PushGateway = when (provider.lowercase()) {
        "fcm" -> {
            require(serviceAccountFile.isNotBlank()) { "management.push.fcm.service-account-file is required when management.push.provider=fcm" }
            val tokens = FcmAccessTokenProvider(Path.of(serviceAccountFile), clock, WebClient.builder().build())
            FcmPushGateway(tokens, WebClient.builder().baseUrl("https://fcm.googleapis.com").build())
        }
        "log" -> LoggingPushGateway()
        else -> error("unknown management.push.provider: $provider (log|fcm)")
    }

    @Bean
    fun notificationService(
        db: DatabaseClient, gateway: PushGateway, audit: AuditService, tx: TransactionRunner, clock: Clock,
        @Value("\${management.push.batch-size:50}") batchSize: Int,
    ) = NotificationService(R2dbcDeviceRepository(db), R2dbcNotificationOutbox(db), gateway, audit, tx, clock, batchSize)

    @Bean
    @ConditionalOnProperty(name = ["management.push.enabled"], havingValue = "true", matchIfMissing = true)
    fun notificationDispatchScheduler(service: NotificationService, lock: DistributedLock) = NotificationDispatchScheduler(service, lock)

    // --- incidents ---
    @Bean
    fun incidentService(
        db: DatabaseClient, notifications: NotificationService, organizations: OrganizationService, audit: AuditService,
        tx: TransactionRunner, clock: Clock,
    ): IncidentService {
        val store = R2dbcIncidentRepository(db)
        return IncidentService(store, store, notifications, organizations, audit, tx, clock)
    }

    // --- integrations ---
    /** Con management.payments.enabled=true cobra en línea (Stripe/Nuvei); si no, queda PENDING_PAYMENT hasta confirmación manual. */
    @Bean
    fun paymentAuthorizer(
        payments: org.stuvvion.management.payments.api.PaymentsApi,
        @org.springframework.beans.factory.annotation.Value("\${management.payments.enabled:false}") enabled: Boolean,
    ): PaymentAuthorizer = if (enabled) org.stuvvion.management.integrations.adapter.output.access.PaymentsApiAuthorizer(payments) else ManualPaymentAuthorizer()

    @Bean
    fun integrationService(
        db: DatabaseClient, organizations: OrganizationService, grants: EffectiveGrantsApi, payments: PaymentAuthorizer,
        audit: AuditService, tx: TransactionRunner, clock: Clock,
    ) = IntegrationService(
        R2dbcIntegrationRepository(db), R2dbcInstallRepository(db), organizations, grants, payments, R2dbcInstallEventStore(db), audit, tx, clock,
    )

    /** Contrato de cargos de integraciones para `billing`. */
    @Bean fun integrationChargesApi(db: DatabaseClient): IntegrationChargesApi = IntegrationChargesService(R2dbcChargeableInstallReader(db))
}
