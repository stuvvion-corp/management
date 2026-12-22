package org.stuvvion.management.billing.domain.model

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** Factura electrónica (SRI) de una factura de STUVVION ya cobrada. */
data class TaxDocument(
    val invoiceId: UUID,
    val organizationId: UUID,
    val status: TaxDocumentStatus,
    val paymentMethod: String,
    val requestNo: Int,
    /** Fecha y comprador quedan fijos mientras no se sepa el resultado: un reintento repite exactamente la misma solicitud. */
    val issueDate: LocalDate?,
    val buyer: TaxBuyer?,
    val externalId: UUID?,
    val accessKey: String?,
    val authorizationNumber: String?,
    val authorizedAt: Instant?,
    val attempts: Int,
    val nextAttemptAt: Instant,
    val lastError: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val version: Long,
) {
    val idempotencyKey: String get() = "$invoiceId-$requestNo"

    fun prepared(buyer: TaxBuyer, issueDate: LocalDate, now: Instant) = copy(buyer = buyer, issueDate = issueDate, updatedAt = now)

    fun waitingForProfile(now: Instant) = copy(nextAttemptAt = now.plus(PROFILE_RECHECK), lastError = PROFILE_MISSING, updatedAt = now)

    /** Resultado desconocido (corte, 5xx): se conserva la solicitud para repetirla igual. */
    fun retryLater(error: String, now: Instant) =
        copy(attempts = attempts + 1, nextAttemptAt = now.plus(backoff(attempts)), lastError = error.take(MAX_ERROR), updatedAt = now)

    /** No se creó ningún comprobante: el próximo intento usa la fecha y los datos fiscales de ese momento. */
    fun refused(error: String, now: Instant) = retryLater(error, now).copy(buyer = null, issueDate = null)

    fun rejected(error: String, now: Instant) = copy(status = TaxDocumentStatus.REJECTED, lastError = error.take(MAX_ERROR), updatedAt = now)

    fun reopened(now: Instant) = copy(
        status = TaxDocumentStatus.PENDING, requestNo = requestNo + 1, buyer = null, issueDate = null, externalId = null, accessKey = null,
        attempts = 0, nextAttemptAt = now, lastError = null, updatedAt = now,
    )

    /** El cobro se devolvió. Si pudo llegar a emitirse, no basta con cancelarla aquí. */
    fun refunded(now: Instant): TaxDocument = when (status) {
        TaxDocumentStatus.PENDING -> copy(status = if (buyer == null) TaxDocumentStatus.CANCELLED else TaxDocumentStatus.VOID_REQUIRED, updatedAt = now)
        TaxDocumentStatus.REJECTED -> copy(status = TaxDocumentStatus.CANCELLED, updatedAt = now)
        TaxDocumentStatus.SENT, TaxDocumentStatus.AUTHORIZED -> copy(status = TaxDocumentStatus.VOID_REQUIRED, updatedAt = now)
        TaxDocumentStatus.CANCELLED, TaxDocumentStatus.VOID_REQUIRED, TaxDocumentStatus.VOIDED -> this
    }

    companion object {
        const val PROFILE_MISSING = "billing_profile_missing"
        private const val MAX_ERROR = 500
        private val PROFILE_RECHECK: Duration = Duration.ofHours(6)

        fun pending(invoice: Invoice, paymentMethod: String, now: Instant) = TaxDocument(
            invoice.id, invoice.organizationId, TaxDocumentStatus.PENDING, paymentMethod, 1, null, null, null, null, null, null, 0, now, null, now, now, 0,
        )

        /** 1, 2, 4… minutos, con tope de una hora. */
        fun backoff(attempts: Int): Duration = Duration.ofMinutes(minOf(1L shl attempts.coerceIn(0, 6), 60L))
    }
}
