package org.stuvvion.management.config

import java.time.Clock
import java.time.Duration
import java.util.UUID
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.transaction.ReactiveTransactionManager
import org.springframework.transaction.reactive.TransactionalOperator
import org.stuvvion.management.audit.adapter.output.persistence.R2dbcAuditEventStore
import org.stuvvion.management.audit.application.service.AuditService
import org.stuvvion.management.catalog.adapter.output.cache.CachingApplicationCatalogReader
import org.stuvvion.management.catalog.adapter.output.cache.CatalogApplicationsCacheCodec
import org.stuvvion.management.catalog.adapter.output.persistence.R2dbcApplicationCatalogReader
import org.stuvvion.management.catalog.application.service.CatalogService
import org.stuvvion.management.catalog.domain.model.CatalogApplication
import org.stuvvion.management.entitlements.adapter.output.access.ComputedEntitlementsReader
import org.stuvvion.management.entitlements.adapter.output.cache.CachingEffectiveEntitlementsReader
import org.stuvvion.management.entitlements.adapter.output.cache.EntitlementCacheKey
import org.stuvvion.management.entitlements.adapter.output.cache.EntitlementsCacheCodec
import org.stuvvion.management.entitlements.adapter.output.persistence.R2dbcSubscriptionRepository
import org.stuvvion.management.entitlements.application.service.EntitlementService
import org.stuvvion.management.entitlements.domain.model.EffectiveEntitlements
import org.stuvvion.management.organizations.adapter.output.cache.CachingOrganizationReader
import org.stuvvion.management.organizations.adapter.output.cache.OrganizationCacheCodec
import org.stuvvion.management.organizations.adapter.output.persistence.R2dbcOrganizationRepository
import org.stuvvion.management.organizations.application.service.OrganizationService
import org.stuvvion.management.organizations.domain.model.Organization
import org.stuvvion.management.plans.adapter.output.persistence.R2dbcPlanRepository
import org.stuvvion.management.plans.application.service.EntitlementDefinitionService
import org.stuvvion.management.plans.application.service.PlanService
import org.stuvvion.management.shared.adapter.cache.CacheFactory
import org.stuvvion.management.shared.adapter.output.persistence.R2dbcTransactionRunner
import org.stuvvion.management.shared.application.port.output.TransactionRunner

@Configuration
class WiringConfig {

    @Bean fun clock(): Clock = Clock.systemUTC()

    @Bean
    fun transactionRunner(manager: ReactiveTransactionManager): TransactionRunner =
        R2dbcTransactionRunner(TransactionalOperator.create(manager))

    @Bean fun auditService(db: DatabaseClient, clock: Clock) = AuditService(R2dbcAuditEventStore(db), clock)

    @Bean
    fun organizationService(
        db: DatabaseClient,
        audit: AuditService,
        tx: TransactionRunner,
        clock: Clock,
        caches: CacheFactory,
        @Value("\${management.cache.organizations.ttl:PT30S}") ttl: Duration,
        @Value("\${management.cache.organizations.max-size:10000}") maxSize: Long,
    ): OrganizationService {
        val persistence = R2dbcOrganizationRepository(db)
        val reader = CachingOrganizationReader(
            persistence,
            caches.create<UUID, Organization>("organizations", ttl, maxSize, { it.toString() }, OrganizationCacheCodec),
        )
        return OrganizationService(persistence, reader, audit, tx, clock)
    }

    @Bean
    fun catalogService(
        db: DatabaseClient,
        caches: CacheFactory,
        @Value("\${management.cache.catalog.ttl:PT5M}") ttl: Duration,
    ): CatalogService = CatalogService(
        CachingApplicationCatalogReader(
            R2dbcApplicationCatalogReader(db),
            caches.create<String, List<CatalogApplication>>("catalog", ttl, 1, { it }, CatalogApplicationsCacheCodec),
        ),
    )

    @Bean
    fun planService(
        db: DatabaseClient,
        audit: AuditService,
        organizations: OrganizationService,
        catalog: CatalogService,
        tx: TransactionRunner,
        clock: Clock,
        @Value("\${management.plans.require-distinct-approver:true}") requireDistinctApprover: Boolean,
    ): PlanService {
        val persistence = R2dbcPlanRepository(db) // implementa PlanRepository y PlanReader
        return PlanService(persistence, persistence, catalog, organizations, audit, tx, clock, requireDistinctApprover)
    }

    @Bean
    fun entitlementDefinitionService(db: DatabaseClient): EntitlementDefinitionService =
        EntitlementDefinitionService(R2dbcPlanRepository(db))

    @Bean
    fun entitlementService(
        db: DatabaseClient,
        plans: PlanService,
        organizations: OrganizationService,
        catalog: CatalogService,
        audit: AuditService,
        tx: TransactionRunner,
        clock: Clock,
        caches: CacheFactory,
        @Value("\${management.cache.entitlements.ttl:PT30S}") ttl: Duration,
        @Value("\${management.cache.entitlements.max-size:50000}") maxSize: Long,
        @Value("\${management.entitlements.validity:PT2M}") validity: Duration,
    ): EntitlementService {
        require(ttl < validity) { "management.cache.entitlements.ttl must be shorter than management.entitlements.validity" }
        val subscriptions = R2dbcSubscriptionRepository(db)
        val computed = ComputedEntitlementsReader(subscriptions, plans, clock, validity)
        val reader = CachingEffectiveEntitlementsReader(
            computed,
            caches.create<EntitlementCacheKey, EffectiveEntitlements>(
                "entitlements", ttl, maxSize, { "${it.organizationId}:${it.appKey}" }, EntitlementsCacheCodec,
            ),
        )
        return EntitlementService(subscriptions, reader, plans, organizations, catalog, audit, tx, clock)
    }
}