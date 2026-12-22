package org.stuvvion.management.billing

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.billing.application.service.InvoiceRefundSettlement
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.support.FakeInvoices
import org.stuvvion.management.support.PassThroughTx

class InvoiceRefundSettlementTest {
    private val now = Instant.parse("2026-12-05T00:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val org = UUID.randomUUID()
    private val repo = FakeInvoices()
    private val audit = object : AuditRecorder { override suspend fun record(record: AuditRecord) {} }
    private val listener = InvoiceRefundSettlement(repo, audit, PassThroughTx, clock)

    private suspend fun paidInvoice(): Invoice {
        val inv = Invoice(UUID.randomUUID(), org, "cms", "2026-12", UUID.randomUUID(), UUID.randomUUID(), InvoiceStatus.PAID, "USD", 5000, null, "x", now, now, 0, emptyList())
        repo.insertIfAbsent(inv)
        return inv
    }

    @Test
    fun `a full refund voids the paid invoice and frees its period for a new charge`() = runTest {
        val inv = paidInvoice()
        listener.onRefunded(UUID.randomUUID(), PaymentPurpose.INVOICE, inv.id, org, fullyRefunded = true)
        assertEquals(InvoiceStatus.VOID, repo.find(inv.id, org)!!.status)
        listener.onRefunded(UUID.randomUUID(), PaymentPurpose.INVOICE, inv.id, org, fullyRefunded = true) // idempotente
        assertEquals(true, repo.insertIfAbsent(inv.copy(id = UUID.randomUUID(), status = InvoiceStatus.DRAFT)))
    }

    @Test
    fun `a partial refund leaves the invoice paid`() = runTest {
        val inv = paidInvoice()
        listener.onRefunded(UUID.randomUUID(), PaymentPurpose.INVOICE, inv.id, org, fullyRefunded = false)
        assertEquals(InvoiceStatus.PAID, repo.find(inv.id, org)!!.status)
    }
}
