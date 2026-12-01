package org.stuvvion.management.payments.application.port.input

import org.stuvvion.management.payments.application.command.WebhookRequest
import org.stuvvion.management.payments.application.result.WebhookResult
import org.stuvvion.management.payments.domain.model.PaymentProvider

interface ProcessWebhook {
    suspend fun process(provider: PaymentProvider, request: WebhookRequest): WebhookResult
}
