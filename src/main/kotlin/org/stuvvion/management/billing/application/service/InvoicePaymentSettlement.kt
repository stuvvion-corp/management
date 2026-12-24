package org.stuvvion.management.billing.application.service

import java.time.Clock
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.payments.api.PaymentSettlementListener
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.api.model.PaymentSettlement
import org.stuvvion.management.billing.application.port.output.InvoiceRepository
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType

/** Marca la factura PAID cuando el proveedor confirma el cobro. Idempotente. Un cobro vencido deja la factura ISSUED (puede reintentarse). */
class InvoicePaymentSettlement(
    private val invoices: InvoiceRepository,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val subscriptions: org.stuvvion.management.entitlements.api.TenantSubscriptionsApi? = null,
    private val tax: TaxInvoicing = TaxInvoicing.Disabled,
    private val renewals: AutoRenewalActivation? = null,
) : PaymentSettlementListener {

    private val actor = Actor("payments", ActorType.SYSTEM)

    override suspend fun onSettled(settlement: PaymentSettlement) {
        if (settlement.purpose != PaymentPurpose.INVOICE || !settlement.succeeded) return
        val paid = tx.inTransaction {
            val invoice = invoices.find(settlement.referenceId, settlement.organizationId) ?: return@inTransaction null
            when (invoice.status) {
                InvoiceStatus.PAID -> invoice
                InvoiceStatus.ISSUED -> {
                    if (!invoices.updateStatus(invoice.id, invoice.version, InvoiceStatus.PAID, null, clock.instant())) throw ConflictException("invoice was modified concurrently")
                    audit.record(AuditRecord(actor, "billing.invoice.paid", "invoice", invoice.id.toString(), invoice.organizationId, AuditOutcome.SUCCESS, null,
                        mapOf("from" to invoice.status.name, "totalMinor" to invoice.totalMinor.toString(), "payment" to settlement.paymentId.toString())))
                    tax.onPaid(invoice, TaxInvoicing.CARD)
                    invoice
                }
                else -> {
                    audit.record(AuditRecord(actor, "billing.invoice.payment_orphan", "invoice", invoice.id.toString(), invoice.organizationId,
                        AuditOutcome.FAILURE, null, mapOf("status" to invoice.status.name, "payment" to settlement.paymentId.toString())))
                    null
                }
            }
        }
        // Primer pago de una suscripción sin prueba: la factura pagada la activa. Idempotente (sin suscripción pendiente no hace nada)
        // y fuera de la transacción de la factura; si falla, la excepción sube y el proveedor/planificador reintenta.
        if (paid != null) {
            subscriptions?.confirmPayment(paid.organizationId, paid.appKey, actor.id, null)
            renewals?.onInvoicePaid(paid, settlement.byCardToken)
        }
    }
}
