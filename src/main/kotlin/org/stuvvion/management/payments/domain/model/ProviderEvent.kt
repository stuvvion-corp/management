package org.stuvvion.management.payments.domain.model

import java.util.UUID

/** Evento ya autenticado del proveedor. [amountMinor]/[currency] se comparan con lo que se pidió cobrar. */
data class ProviderEvent(
    val paymentId: UUID,
    val outcome: WebhookOutcome,
    val providerReference: String?,
    val amountMinor: Long?,
    val currency: String?,
    val authorizationCode: String? = null,
)
