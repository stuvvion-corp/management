package org.stuvvion.management.billing.application.service

import java.util.UUID
import org.stuvvion.management.billing.domain.model.Invoice

/** Lo que cobros y reembolsos necesitan de la factura electrónica. Se llama dentro de la transacción que cambia la factura. */
interface TaxInvoicing {
    suspend fun requireProfile(organizationId: UUID)
    suspend fun onPaid(invoice: Invoice, paymentMethod: String)
    suspend fun onRefunded(invoiceId: UUID)

    /** Facturación electrónica apagada. */
    object Disabled : TaxInvoicing {
        override suspend fun requireProfile(organizationId: UUID) = Unit
        override suspend fun onPaid(invoice: Invoice, paymentMethod: String) = Unit
        override suspend fun onRefunded(invoiceId: UUID) = Unit
    }

    companion object {
        const val CARD = "19"
        const val OTHER_FINANCIAL = "20"
    }
}
