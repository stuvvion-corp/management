package org.stuvvion.management.billing.application.service

import java.util.UUID
import org.stuvvion.management.payments.api.PaymentsApi
import org.stuvvion.management.payments.api.model.CheckoutRequest
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.billing.application.port.input.PayInvoiceOnline
import org.stuvvion.management.billing.application.port.output.InvoiceRepository
import org.stuvvion.management.billing.application.result.InvoiceCheckout
import org.stuvvion.management.billing.domain.model.BillingCaller
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.NotFoundException

class InvoiceCheckoutService(
    private val invoices: InvoiceRepository,
    private val payments: PaymentsApi,
    private val tax: TaxInvoicing = TaxInvoicing.Disabled,
) : PayInvoiceOnline {
    override suspend fun checkout(caller: BillingCaller, organizationId: UUID, invoiceId: UUID, payerEmail: String?): InvoiceCheckout {
        if (caller is BillingCaller.Tenant && caller.organizationId != organizationId) throw NotFoundException("invoice") // no revela ajenas
        val invoice = invoices.find(invoiceId, organizationId) ?: throw NotFoundException("invoice")
        if (invoice.status == InvoiceStatus.DRAFT) throw NotFoundException("invoice") // el tenant no ve borradores
        if (invoice.status != InvoiceStatus.ISSUED) throw ConflictException("invoice is not payable")
        if (invoice.totalMinor <= 0) throw ConflictException("invoice has nothing to pay")
        tax.requireProfile(organizationId)
        val session = payments.startCheckout(
            CheckoutRequest(PaymentPurpose.INVOICE, invoice.id, invoice.organizationId, invoice.totalMinor, invoice.currency,
                "STUVVION invoice ${invoice.period} (${invoice.appKey})", payerEmail),
        )
        return InvoiceCheckout(session.paymentId, session.provider, session.checkoutUrl)
    }

    override suspend fun payWithCard(caller: BillingCaller, organizationId: UUID, invoiceId: UUID, cardToken: String, userId: String, payerEmail: String):
        org.stuvvion.management.payments.api.model.CardPaymentResult {
        if (caller is BillingCaller.Tenant && caller.organizationId != organizationId) throw NotFoundException("invoice")
        val invoice = invoices.find(invoiceId, organizationId) ?: throw NotFoundException("invoice")
        if (invoice.status == InvoiceStatus.DRAFT) throw NotFoundException("invoice")
        if (invoice.status != InvoiceStatus.ISSUED) throw ConflictException("invoice is not payable")
        if (invoice.totalMinor <= 0) throw ConflictException("invoice has nothing to pay")
        tax.requireProfile(organizationId)
        return payments.startCardPayment(
            org.stuvvion.management.payments.api.model.CardPaymentRequest(PaymentPurpose.INVOICE, invoice.id, invoice.organizationId, invoice.totalMinor,
                invoice.currency, "STUVVION invoice ${invoice.period} (${invoice.appKey})", payerEmail, cardToken, userId),
        )
    }
}
