package org.stuvvion.management.billing

import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.billing.application.port.output.PaymentGatewayPort
import org.stuvvion.management.billing.application.result.ChargeResult
import org.stuvvion.management.billing.application.service.BillingService
import org.stuvvion.management.billing.domain.model.BillingCaller
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.billing.domain.model.LineKind
import org.stuvvion.management.billing.domain.service.BillingRules
import org.stuvvion.management.entitlements.api.BillableSubscriptionsApi
import org.stuvvion.management.entitlements.api.model.BillableSubscription
import org.stuvvion.management.plans.api.PlanPricingApi
import org.stuvvion.management.plans.api.model.PlanPrice
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.support.FakeInvoices
import org.stuvvion.management.support.FakeUsageStore
import org.stuvvion.management.support.PassThroughTx
import org.stuvvion.management.usage.application.port.output.IncludedQuantities
import org.stuvvion.management.usage.application.port.output.MetricCatalog
import org.stuvvion.management.usage.application.service.UsageService
import org.stuvvion.management.usage.domain.model.MetricDefinition

class BillingServiceTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-05T00:00:00Z"), ZoneOffset.UTC)
    private val org = UUID.randomUUID()
    private val pv = UUID.randomUUID()
    private val actor = Actor("admin", ActorType.PLATFORM_USER)
    private val usageStore = FakeUsageStore()
    private val repo = FakeInvoices()
    private var charges = 0

    private val usage = UsageService(
        usageStore,
        object : MetricCatalog { override suspend fun all() = mapOf("api.requests" to MetricDefinition("api.requests", "request", "api.requests.monthly")) },
        object : IncludedQuantities { override suspend fun includedFor(organizationId: UUID, appKey: String) = emptyMap<String, Long>() },
        object : org.stuvvion.management.organizations.api.OrganizationLookup {
            override suspend fun exists(id: UUID) = true
            override suspend fun isActive(id: UUID) = true
        },
        object : org.stuvvion.management.catalog.api.ApplicationLookup { override suspend fun isActive(appKey: String) = true },
        PassThroughTx, clock,
    )
    private val pricing = object : PlanPricingApi {
        override suspend fun price(planVersionId: UUID) =
            PlanPrice(planVersionId, "USD", 5000, "RECURRING", "MONTH", mapOf("api.requests.monthly" to 100L))
    }
    private val subs = object : BillableSubscriptionsApi {
        override suspend fun billable(periodEnd: Instant, afterId: UUID?, limit: Int) =
            if (afterId == null) listOf(BillableSubscription(UUID.randomUUID(), org, "cms", pv, Instant.parse("2026-01-01T00:00:00Z"))) else emptyList()
    }
    private val gateway = object : PaymentGatewayPort {
        override suspend fun charge(idempotencyKey: String, organizationId: UUID, amountMinor: Long, currency: String): ChargeResult { charges++; return ChargeResult(true, "ref") }
    }
    private val audit = object : AuditRecorder { override suspend fun record(record: AuditRecord) {} }
    private val service = BillingService(repo, repo, gateway, subs, pricing, usage, audit, PassThroughTx, clock)

    private suspend fun seedUsage(qty: Long) {
        usageStore.aggregate[Triple(org, "2026-11", "api.requests")] = BigDecimal(qty)
        service.upsert(pv, "api.requests", "USD", 2, 10, actor, null) // 2 centavos por cada 10 requests
    }

    @Test
    fun `genera borrador con recurrente y excedente`() = runTest {
        seedUsage(150)
        val r = service.run("2026-11", actor, null)
        assertEquals(1, r.created)
        val inv = repo.invoices.values.single()
        assertEquals(InvoiceStatus.DRAFT, inv.status)
        assertEquals(listOf(LineKind.RECURRING, LineKind.OVERAGE), inv.lines.map { it.kind })
        assertEquals(5000L + 10L, inv.totalMinor) // 50 excedentes × 2 / 10 = 10
    }

    @Test
    fun `reejecutar el mismo periodo no duplica`() = runTest {
        seedUsage(150)
        service.run("2026-11", actor, null)
        val again = service.run("2026-11", actor, null)
        assertEquals(0, again.created); assertEquals(1, again.skippedExisting)
        assertEquals(1, repo.invoices.size)
    }

    @Test
    fun `no se factura un periodo no cerrado`() = runTest {
        assertThrows(InvalidInputException::class.java) { kotlinx.coroutines.runBlocking { service.run("2026-12", actor, null) } }
    }

    @Test
    fun `transiciones validas e invalidas`() = runTest {
        seedUsage(0)
        service.run("2026-11", actor, null)
        val id = repo.invoices.keys.single()
        assertThrows(ConflictException::class.java) { kotlinx.coroutines.runBlocking { service.pay(id, 0, actor, null) } } // DRAFT -> PAID
        service.issue(id, 0, actor, null)
        assertThrows(ConflictException::class.java) { kotlinx.coroutines.runBlocking { service.issue(id, 1, actor, null) } }
        assertEquals(InvoiceStatus.PAID, service.pay(id, 1, actor, null).status)
        assertThrows(ConflictException::class.java) { kotlinx.coroutines.runBlocking { service.void(id, 2, "x", actor, null) } }
    }

    @Test
    fun `una factura marcada pagada a mano se anula y el periodo se puede generar otra vez`() = runTest {
        val manual = BillingService(repo, repo, gateway, subs, pricing, usage, audit, PassThroughTx, clock, settled = { false })
        seedUsage(0)
        manual.run("2026-11", actor, null)
        val id = repo.invoices.keys.single()
        manual.issue(id, 0, actor, null); manual.pay(id, 1, actor, null)
        assertEquals(InvoiceStatus.VOID, manual.void(id, 2, "cobro registrado por error", actor, null).status)
        assertEquals(1, manual.run("2026-11", actor, null).created)
    }

    @Test
    fun `version obsoleta da conflicto`() = runTest {
        seedUsage(0)
        service.run("2026-11", actor, null)
        val id = repo.invoices.keys.single()
        assertThrows(ConflictException::class.java) { kotlinx.coroutines.runBlocking { service.issue(id, 7, actor, null) } }
    }

    @Test
    fun `tenant ajeno y borrador son opacos`() = runTest {
        seedUsage(0)
        service.run("2026-11", actor, null)
        val id = repo.invoices.keys.single()
        assertThrows(NotFoundException::class.java) { kotlinx.coroutines.runBlocking { service.get(BillingCaller.Tenant(UUID.randomUUID()), org, id) } }
        assertThrows(NotFoundException::class.java) { kotlinx.coroutines.runBlocking { service.get(BillingCaller.Tenant(org), org, id) } } // DRAFT oculto
        assertEquals(id, service.get(BillingCaller.Platform, org, id).id)
        assertEquals(0, service.list(BillingCaller.Tenant(org), org, null, 10).items.size)
    }

    @Test
    fun `redondeo del excedente sin double`() {
        assertEquals(1L, BillingRules.overageAmountMinor(BigDecimal("5"), 2, 10)) // 1.0
        assertEquals(1L, BillingRules.overageAmountMinor(BigDecimal("3"), 2, 10)) // 0.6 -> 1
        assertEquals(0L, BillingRules.overageAmountMinor(BigDecimal("2"), 2, 10)) // 0.4 -> 0
    }
}
