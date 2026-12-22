package org.stuvvion.management.payments.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

/** No incluye checkoutUrl ni ids de sesión del proveedor: no hacen falta para operar y la URL es un secreto de facto. */
data class PaymentResponse(
    val id: UUID, val provider: String, val purpose: String, val referenceId: UUID, val organizationId: UUID,
    val amountMinor: Long, val currency: String, val status: String, val providerReference: String?,
    val createdAt: Instant, val settledAt: Instant?, val notifiedAt: Instant?,
    /** Importe ya reembolsado con éxito (el estado del cobro sigue siendo SUCCEEDED: el reembolso es un hecho aparte). */
    val refundedMinor: Long = 0,
)
