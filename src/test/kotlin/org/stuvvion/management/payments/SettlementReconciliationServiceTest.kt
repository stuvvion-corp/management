package org.stuvvion.management.payments

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.stuvvion.management.payments.application.command.ImportSettlementCommand
import org.stuvvion.management.payments.application.port.output.SettlementPaymentLookup
import org.stuvvion.management.payments.application.port.output.SettlementRunRepository
import org.stuvvion.management.payments.application.service.SettlementReconciliationService
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.PaymentSnapshot
import org.stuvvion.management.payments.domain.model.SettlementFindingKind
import org.stuvvion.management.payments.domain.model.SettlementLine
import org.stuvvion.management.payments.domain.model.SettlementRun
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.support.PassThroughTx
import org.stuvvion.management.support.RecordingAudit

class SettlementReconciliationServiceTest {
    private val t0 = Instant.parse("2026-11-01T00:00:00Z")
    private val clock = Clock.fixed(Instant.parse("2026-11-21T12:00:00Z"), ZoneOffset.UTC)
    private val actor = Actor("admin", ActorType.PLATFORM_USER)
    private val ours = listOf(
        PaymentSnapshot(UUID.randomUUID(), "pi_ok", 1000, "USD"),
        PaymentSnapshot(UUID.randomUUID(), "pi_amount", 2000, "USD"),
        PaymentSnapshot(UUID.randomUUID(), "pi_missing", 3000, "USD"),
    )
    private val lookup = object : SettlementPaymentLookup {
        override suspend fun findSucceededByReference(provider: PaymentProvider, references: Collection<String>) = ours.filter { it.providerReference in references }
        override suspend fun listSucceededSettledBetween(provider: PaymentProvider, from: Instant, to: Instant) = ours
    }
    private val saved = mutableListOf<SettlementRun>()
    private val runs = object : SettlementRunRepository {
        override suspend fun insert(run: SettlementRun) { saved += run }
        override suspend fun findById(id: UUID) = saved.firstOrNull { it.id == id }
        override suspend fun list(limit: Int) = saved
    }
    private val svc = SettlementReconciliationService(lookup, runs, RecordingAudit(), PassThroughTx, clock)

    private fun cmd(vararg lines: SettlementLine) = ImportSettlementCommand(PaymentProvider.STRIPE, t0, t0.plusSeconds(86400 * 30), lines.toList())

    @Test fun `reports unknown, missing, amount mismatch and duplicates`() = runTest {
        val run = svc.importExtract(actor, cmd(
            SettlementLine("pi_ok", 1000, "USD", null), SettlementLine("pi_amount", 1999, "USD", null),
            SettlementLine("pi_unknown", 500, "USD", null), SettlementLine("pi_ok", 1000, "USD", null),
        ), null)
        assertEquals(1, run.matchedCount)
        val kinds = run.findings.map { it.kind }.toSet()
        assertEquals(setOf(SettlementFindingKind.AMOUNT_MISMATCH, SettlementFindingKind.UNKNOWN_PAYMENT, SettlementFindingKind.DUPLICATE_LINE, SettlementFindingKind.MISSING_IN_SETTLEMENT), kinds)
        assertEquals("pi_missing", run.findings.first { it.kind == SettlementFindingKind.MISSING_IN_SETTLEMENT }.providerReference)
    }

    @Test fun `a perfect extract is clean`() = runTest {
        val run = svc.importExtract(actor, cmd(SettlementLine("pi_ok", 1000, "USD", null), SettlementLine("pi_amount", 2000, "USD", null), SettlementLine("pi_missing", 3000, "USD", null)), null)
        assertTrue(run.clean)
    }

    @Test fun `validates input`() = runTest {
        assertFailsWith<InvalidInputException> { svc.importExtract(actor, cmd(), null) }
        assertFailsWith<InvalidInputException> { svc.importExtract(actor, cmd(SettlementLine("x", -5, "USD", null)), null) }
        assertFailsWith<InvalidInputException> { svc.importExtract(actor, cmd(SettlementLine("x", 5, "usd", null)), null) }
    }
}
