package org.stuvvion.management.usage

import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.stuvvion.management.catalog.api.ApplicationLookup
import org.stuvvion.management.organizations.api.OrganizationLookup
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.support.FakeUsageStore
import org.stuvvion.management.support.PassThroughTx
import org.stuvvion.management.usage.application.command.UsageEventCommand
import org.stuvvion.management.usage.application.port.output.IncludedQuantities
import org.stuvvion.management.usage.application.port.output.MetricCatalog
import org.stuvvion.management.usage.application.service.UsageService
import org.stuvvion.management.usage.domain.model.MetricDefinition
import org.stuvvion.management.usage.domain.model.RejectionCode
import org.stuvvion.management.usage.domain.model.UsageCaller
import org.stuvvion.management.usage.domain.model.UsageKind

class UsageServiceTest {
    private val now = Instant.parse("2026-11-15T12:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val orgA = UUID.randomUUID()
    private val orgB = UUID.randomUUID()
    private val store = FakeUsageStore()
    private val actor = Actor("svc-cms", ActorType.SERVICE)

    private val service = UsageService(
        store,
        object : MetricCatalog { override suspend fun all() = mapOf("api.requests" to MetricDefinition("api.requests", "request", "api.requests.monthly")) },
        object : IncludedQuantities { override suspend fun includedFor(organizationId: UUID, appKey: String) = mapOf("api.requests.monthly" to 100L) },
        object : OrganizationLookup {
            override suspend fun exists(id: UUID) = id == orgA || id == orgB
            override suspend fun isActive(id: UUID) = exists(id)
        },
        object : ApplicationLookup { override suspend fun isActive(appKey: String) = appKey == "cms" || appKey == "ecommerce" },
        PassThroughTx, clock,
    )

    private fun ev(id: String, qty: String = "10", org: UUID = orgA, app: String = "cms", at: Instant = now, kind: UsageKind = UsageKind.USAGE, corrects: String? = null) =
        UsageEventCommand(id, org, app, "api.requests", kind, BigDecimal(qty), "request", at, corrects, null, 1)

    @Test
    fun `reintentar el mismo evento no suma dos veces`() = runTest {
        val r1 = service.ingest("cms", listOf(ev("e1")), actor)
        val r2 = service.ingest("cms", listOf(ev("e1")), actor)
        assertEquals(1, r1.accepted); assertEquals(0, r2.accepted); assertEquals(1, r2.duplicates)
        assertEquals(BigDecimal("10"), store.aggregate.values.single())
    }

    @Test
    fun `duplicado dentro del mismo lote cuenta una vez`() = runTest {
        val r = service.ingest("cms", listOf(ev("e1"), ev("e1")), actor)
        assertEquals(1, r.accepted); assertEquals(1, r.duplicates)
    }

    @Test
    fun `evento tardio dentro de la ventana se acepta y fuera se rechaza`() = runTest {
        val ok = service.ingest("cms", listOf(ev("late", at = now.minusSeconds(3 * 86400))), actor)
        val old = service.ingest("cms", listOf(ev("old", at = now.minusSeconds(30 * 86400))), actor)
        assertEquals(1, ok.accepted)
        assertEquals(RejectionCode.OUT_OF_WINDOW, old.rejected.single().code)
    }

    @Test
    fun `una correccion compensa sin editar el evento original`() = runTest {
        service.ingest("cms", listOf(ev("e1", "10")), actor)
        val r = service.ingest("cms", listOf(ev("c1", "-4", kind = UsageKind.CORRECTION, corrects = "e1")), actor)
        assertEquals(1, r.accepted)
        assertEquals(BigDecimal("6"), store.aggregate.values.single())
        assertEquals(2, store.events.size)
    }

    @Test
    fun `correccion de un evento inexistente se rechaza`() = runTest {
        val r = service.ingest("cms", listOf(ev("c1", "-4", kind = UsageKind.CORRECTION, corrects = "nope")), actor)
        assertEquals(RejectionCode.UNKNOWN_CORRECTION_TARGET, r.rejected.single().code)
    }

    @Test
    fun `org inexistente y app ajena dan el mismo rechazo opaco`() = runTest {
        val r = service.ingest("cms", listOf(ev("a", org = UUID.randomUUID()), ev("b", app = "ecommerce")), actor)
        assertEquals(listOf(RejectionCode.UNKNOWN_SCOPE, RejectionCode.UNKNOWN_SCOPE), r.rejected.map { it.code })
    }

    @Test
    fun `periodo cerrado rechaza eventos`() = runTest {
        service.closePeriod(orgA, "cms", "2026-11", "billing")
        val r = service.ingest("cms", listOf(ev("e1")), actor)
        assertEquals(RejectionCode.PERIOD_CLOSED, r.rejected.single().code)
    }

    @Test
    fun `cantidad cero o negativa en USAGE es invalida`() = runTest {
        val r = service.ingest("cms", listOf(ev("z", "0"), ev("n", "-1")), actor)
        assertEquals(listOf(RejectionCode.INVALID_QUANTITY, RejectionCode.INVALID_QUANTITY), r.rejected.map { it.code })
    }

    @Test
    fun `resumen calcula excedente y aisla tenants`() = runTest {
        service.ingest("cms", listOf(ev("e1", "130")), actor)
        val s = service.summary(UsageCaller.Tenant(orgA), orgA, "cms", "2026-11")
        assertEquals(BigDecimal("30"), s.metrics.single().overage)
        assertEquals(100L, s.metrics.single().included)
        assertThrows(NotFoundException::class.java) { kotlinx.coroutines.runBlocking { service.summary(UsageCaller.Tenant(orgB), orgA, "cms", "2026-11") } }
        assertThrows(NotFoundException::class.java) { kotlinx.coroutines.runBlocking { service.summary(UsageCaller.Service("ecommerce"), orgA, "cms", "2026-11") } }
    }
}
