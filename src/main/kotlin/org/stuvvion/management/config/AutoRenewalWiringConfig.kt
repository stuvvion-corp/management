package org.stuvvion.management.config

import java.time.Clock
import java.time.Duration
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.r2dbc.core.DatabaseClient
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.billing.adapter.input.scheduler.AutoRenewalScheduler
import org.stuvvion.management.billing.adapter.output.mail.EmailRenewalMailer
import org.stuvvion.management.billing.adapter.output.persistence.R2dbcAutoRenewalRepository
import org.stuvvion.management.billing.adapter.output.persistence.R2dbcBillingRepository
import org.stuvvion.management.billing.adapter.output.security.EncryptedCardTokenVault
import org.stuvvion.management.billing.application.service.AutoRenewalActivation
import org.stuvvion.management.billing.application.service.AutoRenewalService
import org.stuvvion.management.billing.application.service.BillingService
import org.stuvvion.management.billing.application.service.PayableInvoices
import org.stuvvion.management.billing.application.service.RecurringInvoices
import org.stuvvion.management.billing.application.service.TaxInvoicing
import org.stuvvion.management.credentials.application.port.output.CredentialCipher
import org.stuvvion.management.entitlements.api.TenantSubscriptionsApi
import org.stuvvion.management.mail.api.MailSender
import org.stuvvion.management.payments.api.PaymentsApi
import org.stuvvion.management.plans.api.PlanPricingApi
import org.stuvvion.management.shared.application.DistributedLock

/** Renovación automática de suscripciones con tarjeta. */
@Configuration
class AutoRenewalWiringConfig {
    @Bean
    fun autoRenewalActivation(db: DatabaseClient, subscriptions: TenantSubscriptionsApi, clock: Clock) =
        AutoRenewalActivation(R2dbcAutoRenewalRepository(db), subscriptions, clock)

    @Bean
    fun recurringInvoices(db: DatabaseClient, billing: BillingService, clock: Clock) = RecurringInvoices(R2dbcBillingRepository(db), billing, clock)

    @Bean
    fun payableInvoices(db: DatabaseClient, tax: TaxInvoicing) = PayableInvoices(R2dbcBillingRepository(db), tax)

    @Bean
    fun autoRenewalService(
        db: DatabaseClient, payable: PayableInvoices, recurring: RecurringInvoices, payments: PaymentsApi, subscriptions: TenantSubscriptionsApi,
        pricing: PlanPricingApi, cipher: CredentialCipher, mail: MailSender, activation: AutoRenewalActivation, audit: AuditRecorder, clock: Clock,
        @Value("\${management.tenantauth.mail-from:no-reply@localhost}") from: String,
        @Value("\${management.tenantauth.portal-url:http://localhost:3100}") portalUrl: String,
        @Value("\${management.billing.auto-renewal.notice-before:P3D}") noticeBefore: Duration,
    ) = AutoRenewalService(R2dbcAutoRenewalRepository(db), payable, recurring, payments, subscriptions, pricing, EncryptedCardTokenVault(cipher),
        EmailRenewalMailer(mail, from, portalUrl.trimEnd('/')), activation, audit, clock, noticeBefore)

    @Bean
    @ConditionalOnProperty(name = ["management.payments.enabled"], havingValue = "true")
    fun autoRenewalScheduler(service: AutoRenewalService, lock: DistributedLock) = AutoRenewalScheduler(service, lock)
}
