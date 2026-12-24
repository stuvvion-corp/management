package org.stuvvion.management.billing.application.port.input

import java.util.UUID
import org.stuvvion.management.billing.application.result.InvoiceCheckout
import org.stuvvion.management.billing.domain.model.BillingCaller

interface PayInvoiceOnline {
    /** Inicia (o reanuda) el pago en línea de una factura ISSUED. Un tenant solo puede pagar facturas de su organización. */
    suspend fun checkout(caller: BillingCaller, organizationId: UUID, invoiceId: UUID, payerEmail: String?): InvoiceCheckout

    /** Prepara el modal de pago del proveedor (pago único; la tarjeta no queda guardada). */
    suspend fun embeddedCheckout(caller: BillingCaller, organizationId: UUID, invoiceId: UUID, payerEmail: String): org.stuvvion.management.payments.api.model.EmbeddedCheckout

    /** Cobra la factura con una tarjeta tokenizada en el navegador (API directa del proveedor). En pausa hasta tener la certificación PCI DSS. */
    suspend fun payWithCard(caller: BillingCaller, organizationId: UUID, invoiceId: UUID, cardToken: String, userId: String, payerEmail: String): org.stuvvion.management.payments.api.model.CardPaymentResult
}
