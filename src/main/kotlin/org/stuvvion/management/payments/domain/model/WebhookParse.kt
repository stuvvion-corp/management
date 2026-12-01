package org.stuvvion.management.payments.domain.model

sealed interface WebhookParse {
    data class Verified(val event: ProviderEvent) : WebhookParse
    /** Autenticado pero irrelevante (otro tipo de evento, estado intermedio). */
    data object Ignored : WebhookParse
    /** Firma/checksum inválidos o formato inesperado: no se procesa. */
    data object Rejected : WebhookParse
}
