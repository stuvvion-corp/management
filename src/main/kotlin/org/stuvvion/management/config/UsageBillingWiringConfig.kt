package org.stuvvion.management.config

import java.time.Clock
import java.time.Duration
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.r2dbc.core.DatabaseClient
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.billing.adapter.output.payment.FakePaymentGateway
import org.stuvvion.management.billing.adapter.output.persistence.R2dbcBillingRepository
import org.stuvvion.management.billing.application.port.output.PaymentGatewayPort
import org.stuvvion.management.billing.application.service.BillingService
import org.stuvvion.management.billing.application.service.TaxInvoicing
import org.stuvvion.management.catalog.api.ApplicationLookup
import org.stuvvion.management.entitlements.adapter.output.persistence.R2dbcBillableSubscriptions
import org.stuvvion.management.entitlements.api.BillableSubscriptionsApi
import org.stuvvion.management.entitlements.api.EffectiveGrantsApi
import org.stuvvion.management.entitlements.application.port.input.GetEffectiveEntitlements
import org.stuvvion.management.entitlements.application.service.EffectiveGrantsApiImpl
import org.stuvvion.management.integrations.api.IntegrationChargesApi
import org.stuvvion.management.organizations.api.OrganizationLookup
import org.stuvvion.management.plans.adapter.output.persistence.R2dbcPlanPricing
import org.stuvvion.management.plans.api.PlanCatalogApi
import org.stuvvion.management.plans.api.PlanPricingApi
import org.stuvvion.management.shared.adapter.cache.CacheFactory
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.usage.adapter.output.access.EntitlementIncludedQuantities
import org.stuvvion.management.usage.adapter.output.cache.CachingMetricCatalog
import org.stuvvion.management.usage.adapter.output.cache.MetricCatalogCacheCodec
import org.stuvvion.management.usage.adapter.output.persistence.R2dbcMetricCatalog
import org.stuvvion.management.usage.adapter.output.persistence.R2dbcUsageStore
import org.stuvvion.management.usage.application.service.UsageService
import org.stuvvion.management.usage.domain.model.MetricDefinition

@Configuration
class UsageBillingWiringConfig {

    @Bean fun effectiveGrantsApi(entitlements: GetEffectiveEntitlements): EffectiveGrantsApi = EffectiveGrantsApiImpl(entitlements)
    @Bean fun planPricingApi(db: DatabaseClient, catalog: PlanCatalogApi): PlanPricingApi = R2dbcPlanPricing(db, catalog)
    @Bean fun billableSubscriptionsApi(db: DatabaseClient): BillableSubscriptionsApi = R2dbcBillableSubscriptions(db)

    @Bean
    fun usageService(
        db: DatabaseClient, grants: EffectiveGrantsApi, organizations: OrganizationLookup, applications: ApplicationLookup,
        tx: TransactionRunner, clock: Clock, caches: CacheFactory,
        @Value("\${management.usage.late-window:P7D}") lateWindow: Duration,
        @Value("\${management.cache.metrics.ttl:PT5M}") ttl: Duration,
    ): UsageService = UsageService(
        R2dbcUsageStore(db),
        CachingMetricCatalog(
            R2dbcMetricCatalog(db),
            caches.create<String, Map<String, MetricDefinition>>("metrics", ttl, 1, { it }, MetricCatalogCacheCodec),
        ),
        EntitlementIncludedQuantities(grants), organizations, applications, tx, clock, lateWindow,
    )

    @Bean fun paymentGateway(): PaymentGatewayPort = FakePaymentGateway()

    @Bean
    fun billingService(
        db: DatabaseClient, gateway: PaymentGatewayPort, subscriptions: BillableSubscriptionsApi, pricing: PlanPricingApi,
        usage: UsageService, audit: AuditRecorder, tx: TransactionRunner, clock: Clock,
        integrationCharges: IntegrationChargesApi, tax: TaxInvoicing, payments: org.stuvvion.management.payments.api.PaymentsApi,
        @org.springframework.beans.factory.annotation.Value("\${management.payments.refund-window:PT48H}") refundWindow: java.time.Duration,
    ): BillingService {
        val repo = R2dbcBillingRepository(db)
        return BillingService(repo, repo, gateway, subscriptions, pricing, usage, audit, tx, clock, integrationCharges = integrationCharges, tax = tax,
            settled = {
                payments.hasRefundablePayment(org.stuvvion.management.payments.api.model.PaymentPurpose.INVOICE, it,
                    clock.instant().minus(refundWindow.coerceIn(java.time.Duration.ofHours(1), java.time.Duration.ofHours(48))))
            })
    }

    @Bean
    fun firstPaymentService(
        subscriptions: org.stuvvion.management.entitlements.api.TenantSubscriptionsApi, pricing: PlanPricingApi,
        recurring: org.stuvvion.management.billing.application.service.RecurringInvoices, clock: Clock,
    ): org.stuvvion.management.billing.application.port.input.StartFirstPayment =
        org.stuvvion.management.billing.application.service.FirstPaymentService(subscriptions, pricing, recurring, clock)
}