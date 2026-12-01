package org.stuvvion.management.payments.application.port.input

import org.stuvvion.management.payments.application.result.WebhookResult
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.ProviderEvent

/** Aplica un evento ya autenticado (webhook o conciliación) con la misma lógica y garantías. */
interface ApplyProviderEvent {
    suspend fun apply(provider: PaymentProvider, event: ProviderEvent): WebhookResult
}
