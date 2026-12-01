package org.stuvvion.management.payments.application.port.output

import org.stuvvion.management.payments.application.command.WebhookRequest
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.WebhookParse

/** Autentica (firma/checksum) e interpreta una notificación del proveedor. Sin efectos secundarios. */
interface WebhookParser {
    val provider: PaymentProvider
    fun parse(request: WebhookRequest): WebhookParse
}
