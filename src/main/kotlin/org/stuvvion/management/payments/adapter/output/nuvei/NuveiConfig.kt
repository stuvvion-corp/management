package org.stuvvion.management.payments.adapter.output.nuvei

/**
 * Nuvei Ecuador = API Paymentez (https://developers.paymentez.com/api/). Credenciales SERVER (application code + app key) del ambiente.
 * [linkToPayBaseUrl] y [cardsBaseUrl] son hosts distintos en Paymentez (noccapi-* para Link to Pay, ccapi-* para reembolsos de tarjeta).
 */
data class NuveiConfig(
    val appCode: String,
    val appKey: String,
    val linkToPayBaseUrl: String,
    val cardsBaseUrl: String,
    /** IVA en %, aplicado sobre el importe cobrado (que se asume con IVA incluido). Ecuador: 15. */
    val vatPercent: java.math.BigDecimal,
    val fallbackEmail: String?,
    /** Logo de STUVVION en el Checkout; sin él, Nuvei muestra el suyo. */
    val logoUrl: String? = null,
)
