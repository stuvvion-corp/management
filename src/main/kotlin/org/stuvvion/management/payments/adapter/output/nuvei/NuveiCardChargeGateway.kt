package org.stuvvion.management.payments.adapter.output.nuvei

import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.stuvvion.management.payments.application.port.output.CardChargeGateway
import org.stuvvion.management.payments.application.result.CardChargeResult
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.WebhookOutcome
import org.stuvvion.management.payments.domain.service.MinorUnits
import org.stuvvion.management.shared.domain.exception.PaymentProviderException

/**
 * Nuvei Ecuador (Paymentez) API directa: POST {cardsBaseUrl}/v2/transaction/debit/ con el token de tarjeta del SDK JS.
 * Aprobado = transaction.status "success" + status_detail 3. Rechazo = status "failure". Revisión (1) = pendiente:
 * el resultado final llega por el webhook (mismo `dev_reference` = id del cobro). El reto 3DS interactivo (35/36, verify) aún no está soportado:
 * no se puede completar aquí, así que el cliente debe reintentar o pagar con Link to Pay, donde Nuvei muestra el reto.
 */
class NuveiCardChargeGateway(private val web: NuveiHttp, private val config: NuveiConfig) : CardChargeGateway {
    override val provider = PaymentProvider.NUVEI

    override suspend fun charge(payment: Payment, cardToken: String, userId: String, payerEmail: String): CardChargeResult {
        val reply = web.post(config.cardsBaseUrl.trimEnd('/') + "/v2/transaction/debit/", buildBody(payment, cardToken, userId, payerEmail))
        return parse(reply.status, reply.body)
    }

    internal fun buildBody(payment: Payment, cardToken: String, userId: String, email: String): String {
        val total = BigDecimal(MinorUnits.toDecimal(payment.amountMinor, payment.currency))
        val taxable = total.divide(BigDecimal.ONE + config.vatPercent.movePointLeft(2), 2, RoundingMode.HALF_UP)
        val vat = total.subtract(taxable)
        return JsonObject(mapOf(
            "user" to JsonObject(mapOf("id" to JsonPrimitive(userId), "email" to JsonPrimitive(email.take(250)))),
            "order" to JsonObject(mapOf(
                "amount" to JsonPrimitive(total.toDouble()), "description" to JsonPrimitive(payment.description.take(250).ifBlank { "STUVVION" }),
                "dev_reference" to JsonPrimitive(payment.id.toString()), "vat" to JsonPrimitive(vat.toDouble()),
                "taxable_amount" to JsonPrimitive(taxable.toDouble()), "tax_percentage" to JsonPrimitive(config.vatPercent.toDouble()),
            )),
            "card" to JsonObject(mapOf("token" to JsonPrimitive(cardToken))),
        )).toString()
    }

    internal fun parse(httpStatus: Int, body: String): CardChargeResult {
        val root = try { Json.parseToJsonElement(body).jsonObject } catch (_: Exception) { null }
        val tx = root?.get("transaction") as? JsonObject
        if (tx == null) {
            // Errores de validación/tarjeta (4xx) llegan como {"error": {...}}: el intento se rechaza; 5xx o cuerpo ilegible = fallo del proveedor.
            if (httpStatus in 400..499) return CardChargeResult(WebhookOutcome.DECLINED, null, null, null, "card_rejected")
            throw PaymentProviderException("nuvei_bad_response")
        }
        val status = tx.str("status")
        val detail = tx.str("status_detail")?.toIntOrNull()
        val id = tx.str("id")
        val amount = tx.str("amount")?.let { MinorUnits.toMinor(it, "USD") }
        return when {
            status == "success" && detail == 3 -> CardChargeResult(WebhookOutcome.SUCCEEDED, id, tx.str("authorization_code")?.take(64), amount, null)
            status == "failure" || status == "cancelled" -> CardChargeResult(WebhookOutcome.DECLINED, id, null, null, tx.str("message")?.take(200) ?: "declined")
            else -> CardChargeResult(null, id, null, null, if (detail in CHALLENGE) "3ds_challenge_required" else "pending",
                awaitingResult = detail !in CHALLENGE)
        }
    }

    private companion object { val CHALLENGE = setOf(35, 36) }

    private fun JsonObject.str(k: String): String? = this[k]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }?.takeIf { it.isNotBlank() }
}
