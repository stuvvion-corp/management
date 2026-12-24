package org.stuvvion.management.billing.domain.model

import java.time.Duration
import java.time.Instant
import java.util.UUID

data class AutoRenewal(
    val id: UUID,
    val organizationId: UUID,
    val appKey: String,
    val subscriptionId: UUID,
    val status: AutoRenewalStatus,
    /** Factura con la que se autentica la tarjeta. */
    val invoiceId: UUID,
    val consent: RenewalConsent,
    val payerEmail: String,
    val card: RenewalCard,
    /** Fin del período pagado: cuándo toca renovar. */
    val dueAt: Instant?,
    val nextAttemptAt: Instant?,
    val attempts: Int,
    val noticeSentFor: Instant?,
    val reason: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val version: Long,
) {
    /** Primer cobro aprobado, o renovación pagada: queda programada para el próximo vencimiento. */
    fun scheduled(dueAt: Instant, now: Instant): AutoRenewal =
        copy(status = AutoRenewalStatus.ACTIVE, dueAt = dueAt, nextAttemptAt = dueAt, attempts = 0, reason = null, updatedAt = now)

    fun postponed(until: Instant, now: Instant): AutoRenewal = copy(nextAttemptAt = until, updatedAt = now)

    /** El cobro se envió y no se sabe el resultado: cuenta como intento y se vuelve a mirar al día siguiente. */
    fun awaitingResult(now: Instant): AutoRenewal = copy(attempts = attempts + 1, reason = AWAITING, nextAttemptAt = now.plus(Duration.ofDays(1)), updatedAt = now)

    fun declined(now: Instant): AutoRenewal {
        val delay = RETRY_DELAYS.getOrNull(attempts) ?: return copy(attempts = attempts + 1).failed(DECLINED, now)
        return copy(attempts = attempts + 1, reason = DECLINED, nextAttemptAt = now.plus(delay), updatedAt = now)
    }

    fun failed(reason: String, now: Instant): AutoRenewal = copy(status = AutoRenewalStatus.FAILED, reason = reason, nextAttemptAt = null, updatedAt = now)

    /** El token se borra: aunque la fila quede como prueba de la aceptación, ya no se puede cobrar. */
    fun cancelled(reason: String, now: Instant): AutoRenewal =
        copy(status = AutoRenewalStatus.CANCELLED, reason = reason, nextAttemptAt = null, card = card.copy(tokenCipher = null, tokenKeyId = null), updatedAt = now)

    companion object {
        const val DECLINED = "declined"
        const val AWAITING = "awaiting_result"
        const val UNRESOLVED = "unresolved_charge"
        const val CONSENT_REQUIRED = "consent_required"
        /** Tras el cobro del vencimiento se reintenta a 1, 2 y 3 días del rechazo anterior; después se deja de cobrar. */
        val RETRY_DELAYS: List<Duration> = listOf(1L, 2L, 3L).map(Duration::ofDays)
        /** Sin resultado del proveedor tras este plazo no se vuelve a cobrar solo: lo revisa una persona. */
        val UNRESOLVED_AFTER: Duration = Duration.ofDays(7)
    }
}
