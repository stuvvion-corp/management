package org.stuvvion.management.payments.adapter.input.web.controller

import org.slf4j.LoggerFactory
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.payments.application.command.WebhookRequest
import org.stuvvion.management.payments.application.port.input.ProcessWebhook
import org.stuvvion.management.payments.application.result.WebhookResult
import org.stuvvion.management.payments.domain.model.PaymentProvider

/**
 * Notificaciones de los proveedores. Son públicas (sin JWT): la autenticidad la da la firma/checksum que valida el parser ANTES de tocar la base.
 * Nunca se registra el cuerpo ni las cabeceras. 200 = recibido (no reintentar); 400 = rechazado; 5xx = el proveedor debe reintentar.
 */
@RestController
@RequestMapping("/api/v1/payments/webhooks")
class PaymentWebhookController(private val webhooks: ProcessWebhook) {
    private val log = LoggerFactory.getLogger(PaymentWebhookController::class.java)

    @PostMapping("/stripe")
    suspend fun stripe(@RequestHeader("Stripe-Signature", required = false) signature: String?, @RequestBody body: String): ResponseEntity<String> =
        respond(PaymentProvider.STRIPE, WebhookRequest(signature?.let { mapOf("stripe-signature" to it) } ?: emptyMap(), emptyMap(), body))

    /** Nuvei Ecuador (Paymentez) envía un POST JSON; el parser valida `transaction.stoken` sobre el cuerpo crudo. */
    @PostMapping("/nuvei")
    suspend fun nuvei(@RequestBody(required = false) body: String?): ResponseEntity<String> =
        respond(PaymentProvider.NUVEI, WebhookRequest(emptyMap(), emptyMap(), body.orEmpty()))

    private suspend fun respond(provider: PaymentProvider, request: WebhookRequest): ResponseEntity<String> =
        when (webhooks.process(provider, request)) {
            WebhookResult.REJECTED -> {
                log.warn("payment webhook rejected provider={}", provider)
                ResponseEntity.badRequest().body("REJECTED")
            }
            WebhookResult.PROCESSED, WebhookResult.IGNORED -> ResponseEntity.ok("OK")
        }
}
