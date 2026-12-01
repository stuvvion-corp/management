package org.stuvvion.management.payments

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.integrations.application.port.output.InstallEventStore
import org.stuvvion.management.integrations.application.port.output.InstallRepository
import org.stuvvion.management.integrations.application.query.ListInstallsQuery
import org.stuvvion.management.integrations.application.service.IntegrationPaymentSettlement
import org.stuvvion.management.integrations.domain.model.CommercialTerms
import org.stuvvion.management.integrations.domain.model.InstallEvent
import org.stuvvion.management.integrations.domain.model.InstallEventType
import org.stuvvion.management.integrations.domain.model.InstallStatus
import org.stuvvion.management.integrations.domain.model.IntegrationInstall
import org.stuvvion.management.integrations.domain.model.PricingModel
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.api.model.PaymentSettlement
import org.stuvvion.management.support.PassThroughTx
import org.stuvvion.management.support.RecordingAudit

class SettlementListenersTest {
    private val now = Instant.parse("2026-11-16T12:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val org = UUID.randomUUID()

    private class Installs(var install: IntegrationInstall?) : InstallRepository {
        override suspend fun insert(install: IntegrationInstall) = install
        override suspend fun findById(id: UUID) = install?.takeIf { it.id == id }
        override suspend fun update(install: IntegrationInstall, expectedVersion: Long): IntegrationInstall? =
            install.copy(version = expectedVersion + 1).also { this.install = it }
        override suspend fun liveIntegrationIds(organizationId: UUID, appKey: String) = emptySet<UUID>()
        override suspend fun list(query: ListInstallsQuery) = listOfNotNull(install)
    }

    private class Events : InstallEventStore {
        val types = mutableListOf<InstallEventType>()
        override suspend fun append(id: UUID, installId: UUID, type: InstallEventType, now: Instant) { types += type }
        override suspend fun listForApp(appKey: String, after: Instant?, afterId: UUID?, limit: Int): List<InstallEvent> = emptyList()
    }

    private fun install(status: InstallStatus) = IntegrationInstall(
        UUID.randomUUID(), UUID.randomUUID(), org, "cms", status, CommercialTerms(PricingModel.ONE_TIME, "USD", 1000, 0, null, 0, 0),
        null, "pay-1", "u", now, now, null, null, 0, "https://pay.example/x",
    )

    private fun settlement(i: IntegrationInstall, ok: Boolean) = PaymentSettlement(UUID.randomUUID(), PaymentPurpose.INTEGRATION_INSTALL, i.id, org, ok, "stripe:pi_1")

    @Test fun `successful payment activates a pending install exactly once`() = runTest {
        val i = install(InstallStatus.PENDING_PAYMENT); val repo = Installs(i); val ev = Events()
        val l = IntegrationPaymentSettlement(repo, ev, RecordingAudit(), PassThroughTx, clock)
        l.onSettled(settlement(i, true)); l.onSettled(settlement(i, true)) // reintento: ya no está pendiente
        assertEquals(InstallStatus.ACTIVE, repo.install!!.status); assertEquals(null, repo.install!!.checkoutUrl)
        assertEquals("stripe:pi_1", repo.install!!.paymentReference); assertEquals(listOf(InstallEventType.ACTIVATED), ev.types)
    }

    @Test fun `expired payment rejects the install so the tenant can request again`() = runTest {
        val i = install(InstallStatus.PENDING_PAYMENT); val repo = Installs(i); val ev = Events()
        IntegrationPaymentSettlement(repo, ev, RecordingAudit(), PassThroughTx, clock).onSettled(settlement(i, false))
        assertEquals(InstallStatus.REJECTED, repo.install!!.status); assertEquals(listOf(InstallEventType.REJECTED), ev.types)
    }

    @Test fun `payment for an install that is no longer pending is flagged, not activated`() = runTest {
        val i = install(InstallStatus.REJECTED); val repo = Installs(i); val audit = RecordingAudit()
        IntegrationPaymentSettlement(repo, Events(), audit, PassThroughTx, clock).onSettled(settlement(i, true))
        assertEquals(InstallStatus.REJECTED, repo.install!!.status)
        assertTrue(audit.records.any { it.action == "integration.install.payment_orphan" && it.outcome == AuditOutcome.FAILURE })
    }

    @Test fun `settlement of another organization or purpose is ignored`() = runTest {
        val i = install(InstallStatus.PENDING_PAYMENT); val repo = Installs(i)
        val l = IntegrationPaymentSettlement(repo, Events(), RecordingAudit(), PassThroughTx, clock)
        l.onSettled(settlement(i, true).copy(organizationId = UUID.randomUUID()))
        l.onSettled(settlement(i, true).copy(purpose = PaymentPurpose.INVOICE))
        assertEquals(InstallStatus.PENDING_PAYMENT, repo.install!!.status)
    }
}
