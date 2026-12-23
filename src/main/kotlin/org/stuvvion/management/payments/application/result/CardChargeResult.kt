package org.stuvvion.management.payments.application.result

import org.stuvvion.management.payments.domain.model.WebhookOutcome

/**
 * [outcome] null = sin resultado final: el cobro sigue abierto. Con [awaitingResult] el proveedor aún puede aprobarlo (revisión) y lo resuelven el
 * webhook o la conciliación; sin él nadie puede completarlo (reto 3DS, no soportado aquí) y el cliente puede reintentar.
 */
data class CardChargeResult(val outcome: WebhookOutcome?, val providerReference: String?, val authorizationCode: String?, val amountMinor: Long?, val message: String?,
    val awaitingResult: Boolean = false)
