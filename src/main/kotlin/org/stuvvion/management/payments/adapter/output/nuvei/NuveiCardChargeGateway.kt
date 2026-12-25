package org.stuvvion.management.payments.adapter.output.nuvei

import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.stuvvion.management.payments.api.model.SavedCardInfo
import org.stuvvion.management.payments.api.model.ThreeDsAction
import org.stuvvion.management.payments.api.model.ThreeDsBrowser
import org.stuvvion.management.payments.api.model.ThreeDsStep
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
 * el resultado final llega por el webhook (mismo `dev_reference` = id del cobro).
 * Con [ThreeDsBrowser] pide 3DS: 35 = reconocer el navegador, 36 = reto del banco; ambos siguen con `/v2/transaction/verify`. Sin él, o si el banco pide
 * OTP (31, no soportado), el cobro no se puede completar aquí y el cliente debe pagar con el modal de Nuvei, que resuelve los dos.
 */
class NuveiCardChargeGateway(private val web: NuveiHttp, private val config: NuveiConfig) : CardChargeGateway {
    override val provider = PaymentProvider.NUVEI

    override suspend fun charge(payment: Payment, cardToken: String, userId: String, payerEmail: String, threeDs: ThreeDsBrowser?): CardChargeResult {
        val reply = web.post(config.cardsBaseUrl.trimEnd('/') + "/v2/transaction/debit/", buildBody(payment, cardToken, userId, payerEmail, threeDs))
        return parse(reply.status, reply.body)
    }

    // Nuvei no devuelve los últimos dígitos al reutilizar una tarjeta ya guardada: hay que leerlos de su lista.
    override suspend fun describe(userId: String, cardToken: String): SavedCardInfo? = try {
        val url = config.cardsBaseUrl.trimEnd('/') + "/v2/card/list?uid=" + URLEncoder.encode(userId, Charsets.UTF_8)
        val reply = web.get(url)
        if (reply.status != 200) null else parseCard(reply.body, cardToken)
    } catch (_: PaymentProviderException) { null }

    internal fun parseCard(body: String, cardToken: String): SavedCardInfo? {
        val cards = try { Json.parseToJsonElement(body).jsonObject["cards"] as? JsonArray } catch (_: Exception) { null } ?: return null
        val card = cards.filterIsInstance<JsonObject>().firstOrNull { it.str("token") == cardToken } ?: return null
        val month = card.str("expiry_month"); val year = card.str("expiry_year")
        return SavedCardInfo(card.str("type")?.take(8), card.str("number")?.takeIf { it.matches(Regex("\\d{4}")) }, if (month != null && year != null) "$month/$year" else null)
    }

    override suspend fun continueAuthentication(payment: Payment, userId: String, step: ThreeDsStep, cres: String?): CardChargeResult {
        val tx = payment.cardAttemptReference ?: throw PaymentProviderException("no_provider_transaction")
        val reply = web.post(config.cardsBaseUrl.trimEnd('/') + "/v2/transaction/verify", buildVerifyBody(tx, userId, step, cres))
        // Un error sin transacción no dice si el cobro se aprobó (p. ej. ya se había verificado): lo resuelve la conciliación.
        if (reply.status in 400..499) throw PaymentProviderException("nuvei_http_${reply.status}")
        return parse(reply.status, reply.body)
    }

    internal fun buildVerifyBody(transactionId: String, userId: String, step: ThreeDsStep, cres: String?): String = JsonObject(mapOf(
        "user" to JsonObject(mapOf("id" to JsonPrimitive(userId))),
        "transaction" to JsonObject(mapOf("id" to JsonPrimitive(transactionId))),
        "type" to JsonPrimitive(if (step == ThreeDsStep.METHOD) "AUTHENTICATION_CONTINUE" else "BY_CRES"),
        "value" to JsonPrimitive(cres.orEmpty()), "more_info" to JsonPrimitive(true),
    )).toString()

    internal fun buildBody(payment: Payment, cardToken: String, userId: String, email: String, threeDs: ThreeDsBrowser? = null): String {
        val base = mapOf(
            "user" to JsonObject(mapOf("id" to JsonPrimitive(userId), "email" to JsonPrimitive(email.take(250)))),
            "order" to JsonObject(NuveiOrder.of(payment, config.vatPercent)),
            "card" to JsonObject(mapOf("token" to JsonPrimitive(cardToken))),
        )
        return JsonObject(if (threeDs == null) base else base + ("extra_params" to extraParams(threeDs))).toString()
    }

    private fun extraParams(b: ThreeDsBrowser) = JsonObject(mapOf(
        // process_anyway=false: si la autenticación falla no se cobra.
        "threeDS2_data" to JsonObject(mapOf(
            "term_url" to JsonPrimitive(b.termUrl), "device_type" to JsonPrimitive("browser"), "process_anyway" to JsonPrimitive(false),
        )),
        "browser_info" to JsonObject(mapOf(
            "ip" to JsonPrimitive(b.ip.orEmpty()), "language" to JsonPrimitive(b.language), "java_enabled" to JsonPrimitive(b.javaEnabled),
            "js_enabled" to JsonPrimitive(true), "color_depth" to JsonPrimitive(b.colorDepth), "screen_height" to JsonPrimitive(b.screenHeight),
            "screen_width" to JsonPrimitive(b.screenWidth), "timezone_offset" to JsonPrimitive(b.timezoneOffset),
            "user_agent" to JsonPrimitive(b.userAgent), "accept_header" to JsonPrimitive(b.acceptHeader),
        )),
    ))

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
            detail == METHOD || detail == CHALLENGE -> {
                val action = if (id == null) null else action(root, detail)
                CardChargeResult(null, id, null, null, "3ds_challenge_required", threeDs = action)
            }
            detail == OTP -> CardChargeResult(null, id, null, null, "otp_required")
            else -> CardChargeResult(null, id, null, null, "pending", awaitingResult = true)
        }
    }

    private fun action(root: JsonObject, detail: Int): ThreeDsAction? {
        val browser = (root["3ds"] as? JsonObject)?.get("browser_response") as? JsonObject ?: return null
        return if (detail == METHOD) browser.str("hidden_iframe")?.let { ThreeDsAction(ThreeDsStep.METHOD, it) }
        else browser.str("challenge_request")?.let { ThreeDsAction(ThreeDsStep.CHALLENGE, it) }
    }

    private companion object { const val OTP = 31; const val METHOD = 35; const val CHALLENGE = 36 }

    private fun JsonObject.str(k: String): String? = this[k]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }?.takeIf { it.isNotBlank() }
}
