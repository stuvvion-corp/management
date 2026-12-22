package org.stuvvion.management.billing.application.port.output

import java.util.UUID
import org.stuvvion.management.billing.application.result.EmissionRequest
import org.stuvvion.management.billing.application.result.IssuedInvoice

/**
 * Facturación electrónica de STUVVION como emisor. Falla con
 * [org.stuvvion.management.billing.application.result.EmissionRefused] (no se creó nada) o
 * [org.stuvvion.management.billing.application.result.EmissionUnavailable] (pudo crearse).
 */
interface ElectronicInvoiceIssuer {
    suspend fun emit(request: EmissionRequest): IssuedInvoice
    suspend fun status(externalId: UUID): IssuedInvoice
    suspend fun pdf(externalId: UUID): ByteArray
}
