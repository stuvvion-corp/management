package org.stuvvion.management.billing.application.port.input

import java.util.UUID
import org.stuvvion.management.billing.application.result.InvoiceCheckout
import org.stuvvion.management.billing.domain.model.BillingCaller

interface PayInvoiceOnline {
    /** Inicia (o reanuda) el pago en línea de una factura ISSUED. Un tenant solo puede pagar facturas de su organización. */
    suspend fun checkout(caller: BillingCaller, organizationId: UUID, invoiceId: UUID, payerEmail: String?): InvoiceCheckout
}
