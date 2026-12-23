package org.stuvvion.management.observability.application.port.output

import java.time.Instant
import org.stuvvion.management.observability.domain.model.Attention
import org.stuvvion.management.observability.domain.model.PaymentTotals
import org.stuvvion.management.observability.domain.model.TaxDocumentTotals

/** Cifras agregadas de otros contextos, solo lectura (ADR-007). */
interface BusinessHealthReader {
    suspend fun payments(from: Instant, to: Instant): PaymentTotals
    suspend fun taxDocuments(from: Instant, to: Instant): TaxDocumentTotals
    /** [lateSince]: lo que sigue sin procesar desde antes de esa hora se considera atrasado. */
    suspend fun attention(lateSince: Instant): Attention
}
