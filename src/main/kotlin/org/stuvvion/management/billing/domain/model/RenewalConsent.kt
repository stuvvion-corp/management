package org.stuvvion.management.billing.domain.model

import java.time.Instant

/** Lo que el cliente aceptó: cuánto, cada cuánto y con qué condiciones. Es la prueba ante un contracargo. */
data class RenewalConsent(
    val amountMinor: Long,
    val currency: String,
    val period: String,
    val termsVersion: String,
    val acceptedAt: Instant,
    val acceptedBy: String,
    val ip: String?,
) {
    /** Solo se cobra el mismo período y hasta el importe aceptado. */
    fun covers(amountMinor: Long, currency: String, period: String?): Boolean =
        amountMinor in 1..this.amountMinor && currency == this.currency && period == this.period
}
