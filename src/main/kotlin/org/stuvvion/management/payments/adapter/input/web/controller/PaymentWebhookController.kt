package org.stuvvion.management.payments.adapter.input.web.controller

import kotlinx.coroutines.CancellationException
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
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
 * Nunca se registra el cuerpo ni las cabeceras. 200 = recibido (no reintentar).
 * Los demás códigos dependen del proveedor: Stripe reintenta con 5xx (400 = rechazado); Nuvei reintenta con cualquier código menor de 500 y con 5xx DEJA de hacerlo.
 */
@RestController
@RequestMapping("/api/v1/payments/webhooks")
class PaymentWebhookController(private val webhooks: ProcessWebhook) {
    private val log = LoggerFactory.getLogger(PaymentWebhookController::class.java)

    @PostMapping("/stripe")
    suspend fun stripe(@RequestHeader("Stripe-Signature", required = false) signature: String?, @RequestBody body: String): ResponseEntity<String> =
        respond(PaymentProvider.STRIPE, WebhookRequest(signature?.let { mapOf("stripe-signature" to it) } ?: emptyMap(), emptyMap(), body))

    /** Nuvei Ecuador (Paymentez) envía un POST JSON; el parser valida `transaction.stoken` sobre el cuerpo crudo. 203 = firma inválida; 409 = que lo reintente. */
    @PostMapping("/nuvei")
    suspend fun nuvei(@RequestBody(required = false) body: String?): ResponseEntity<String> = try {
        val reply = respond(PaymentProvider.NUVEI, WebhookRequest(emptyMap(), emptyMap(), body.orEmpty()))
        if (reply.statusCode == HttpStatus.BAD_REQUEST) ResponseEntity.status(HttpStatus.NON_AUTHORITATIVE_INFORMATION).body("REJECTED") else reply
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log.error("nuvei webhook failed error={}", e.javaClass.simpleName)
        ResponseEntity.status(HttpStatus.CONFLICT).body("RETRY")
    }

    private suspend fun respond(provider: PaymentProvider, request: WebhookRequest): ResponseEntity<String> =
        when (webhooks.process(provider, request)) {
            WebhookResult.REJECTED -> {
                log.warn("payment webhook rejected provider={}", provider)
                ResponseEntity.badRequest().body("REJECTED")
            }
            WebhookResult.PROCESSED, WebhookResult.IGNORED -> ResponseEntity.ok("OK")
        }
}
