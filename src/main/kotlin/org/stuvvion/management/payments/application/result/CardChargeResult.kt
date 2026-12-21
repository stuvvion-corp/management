package org.stuvvion.management.payments.application.result

import org.stuvvion.management.payments.domain.model.WebhookOutcome

/** [outcome] null = pendiente (revisión o reto 3DS del emisor): el cobro sigue abierto y lo resuelve el webhook. */
data class CardChargeResult(val outcome: WebhookOutcome?, val providerReference: String?, val authorizationCode: String?, val amountMinor: Long?, val message: String?)
