package org.stuvvion.management.payments.domain.model

/** DECLINED = intento rechazado: el cliente puede reintentar en la misma página, el cobro sigue PENDING. */
enum class WebhookOutcome { SUCCEEDED, DECLINED, EXPIRED, REVERSED }
