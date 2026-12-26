package org.stuvvion.management.metrics.domain.model

import java.math.BigDecimal
import java.util.UUID

/** Cliente con el contacto de su propietario (si ya tiene cuenta). No se guarda teléfono. */
data class ClientContact(val organizationId: UUID, val name: String, val slug: String, val status: String, val contactName: String?, val contactEmail: String?)
data class ClientUsage(val organizationId: UUID, val organizationName: String, val appKey: String, val metric: String, val quantity: BigDecimal)
/** Una factura del periodo, o un cliente sin factura (campos de factura nulos). */
data class ClientBilling(
    val client: ClientContact, val invoiceId: UUID?, val appKey: String?, val invoiceStatus: String?,
    val currency: String?, val totalMinor: Long?, val taxStatus: String?,
)
data class PaymentContext(val paymentId: UUID, val client: ClientContact, val appKey: String?)
