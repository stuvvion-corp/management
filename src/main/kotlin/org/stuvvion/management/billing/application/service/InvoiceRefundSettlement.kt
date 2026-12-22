package org.stuvvion.management.billing.application.service

import java.time.Clock
import java.util.UUID
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.billing.application.port.output.InvoiceRepository
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.billing.domain.service.BillingRules
import org.stuvvion.management.payments.api.RefundSettlementListener
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType

/** Un reembolso total anula la factura pagada: su período queda libre para volver a generar el cobro. Idempotente. */
class InvoiceRefundSettlement(
    private val invoices: InvoiceRepository,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val tax: TaxInvoicing = TaxInvoicing.Disabled,
) : RefundSettlementListener {
    private val actor = Actor("payments", ActorType.SYSTEM)

    override suspend fun onRefunded(paymentId: UUID, purpose: PaymentPurpose, referenceId: UUID, organizationId: UUID, fullyRefunded: Boolean) {
        if (purpose != PaymentPurpose.INVOICE || !fullyRefunded) return
        tx.inTransaction {
            val invoice = invoices.find(referenceId, organizationId) ?: return@inTransaction
            if (invoice.status != InvoiceStatus.PAID) return@inTransaction // ya anulada o nunca pagada: nada que hacer
            BillingRules.requireTransition(invoice.status, InvoiceStatus.VOID)
            if (!invoices.updateStatus(invoice.id, invoice.version, InvoiceStatus.VOID, "refunded: payment $paymentId", clock.instant())) throw ConflictException("invoice was modified concurrently")
            tax.onRefunded(invoice.id)
            audit.record(AuditRecord(actor, "billing.invoice.void", "invoice", invoice.id.toString(), invoice.organizationId, AuditOutcome.SUCCESS, null,
                mapOf("from" to invoice.status.name, "reason" to "refunded", "payment" to paymentId.toString())))
        }
    }
}
