package org.stuvvion.management.billing.application.service

import java.util.UUID
import org.stuvvion.management.billing.application.port.output.InvoiceRepository
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.NotFoundException

/** Factura que el cliente puede pagar ahora, con los datos fiscales que exige la factura electrónica. */
class PayableInvoices(private val invoices: InvoiceRepository, private val tax: TaxInvoicing) {
    suspend fun require(organizationId: UUID, invoiceId: UUID): Invoice {
        val invoice = invoices.find(invoiceId, organizationId) ?: throw NotFoundException("invoice")
        if (invoice.status == InvoiceStatus.DRAFT) throw NotFoundException("invoice") // el tenant no ve borradores
        if (invoice.status != InvoiceStatus.ISSUED) throw ConflictException("invoice is not payable")
        if (invoice.totalMinor <= 0) throw ConflictException("invoice has nothing to pay")
        tax.requireProfile(organizationId)
        return invoice
    }
}
