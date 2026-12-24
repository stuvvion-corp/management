package org.stuvvion.management.billing.application.service

import java.util.UUID
import org.stuvvion.management.payments.api.PaymentsApi
import org.stuvvion.management.payments.api.model.CardPaymentRequest
import org.stuvvion.management.payments.api.model.CardPaymentResult
import org.stuvvion.management.payments.api.model.CheckoutRequest
import org.stuvvion.management.payments.api.model.EmbeddedCheckout
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.billing.application.port.input.PayInvoiceOnline
import org.stuvvion.management.billing.application.result.InvoiceCheckout
import org.stuvvion.management.billing.domain.model.BillingCaller
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.NotFoundException

class InvoiceCheckoutService(
    private val payable: PayableInvoices,
    private val payments: PaymentsApi,
    /** El formulario propio (`pay-card`) exige que STUVVION tenga la certificación PCI DSS. Sin ella queda en pausa. */
    private val directCardEnabled: Boolean = false,
) : PayInvoiceOnline {
    override suspend fun checkout(caller: BillingCaller, organizationId: UUID, invoiceId: UUID, payerEmail: String?): InvoiceCheckout {
        val session = payments.startCheckout(request(require(caller, organizationId, invoiceId), payerEmail))
        return InvoiceCheckout(session.paymentId, session.provider, session.checkoutUrl)
    }

    override suspend fun embeddedCheckout(caller: BillingCaller, organizationId: UUID, invoiceId: UUID, payerEmail: String): EmbeddedCheckout =
        payments.startEmbeddedCheckout(request(require(caller, organizationId, invoiceId), payerEmail))

    override suspend fun payWithCard(caller: BillingCaller, organizationId: UUID, invoiceId: UUID, cardToken: String, userId: String, payerEmail: String): CardPaymentResult {
        if (!directCardEnabled) throw ConflictException("direct card payments are paused")
        val r = request(require(caller, organizationId, invoiceId), payerEmail)
        return payments.startCardPayment(CardPaymentRequest(r.purpose, r.referenceId, r.organizationId, r.amountMinor, r.currency, r.description, payerEmail, cardToken, userId))
    }

    private suspend fun require(caller: BillingCaller, organizationId: UUID, invoiceId: UUID): Invoice {
        if (caller is BillingCaller.Tenant && caller.organizationId != organizationId) throw NotFoundException("invoice") // no revela ajenas
        return payable.require(organizationId, invoiceId)
    }

    private fun request(invoice: Invoice, payerEmail: String?) = CheckoutRequest(PaymentPurpose.INVOICE, invoice.id, invoice.organizationId, invoice.totalMinor,
        invoice.currency, "STUVVION invoice ${invoice.period} (${invoice.appKey})", payerEmail)
}
