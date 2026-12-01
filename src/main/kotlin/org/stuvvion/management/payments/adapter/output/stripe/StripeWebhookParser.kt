package org.stuvvion.management.payments.adapter.output.stripe

import java.time.Clock
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.stuvvion.management.payments.application.command.WebhookRequest
import org.stuvvion.management.payments.application.port.output.WebhookParser
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.ProviderEvent
import org.stuvvion.management.payments.domain.model.WebhookOutcome
import org.stuvvion.management.payments.domain.model.WebhookParse

class StripeWebhookParser(private val webhookSecret: String, private val toleranceSeconds: Long, private val clock: Clock) : WebhookParser {
    override val provider = PaymentProvider.STRIPE

    override fun parse(request: WebhookRequest): WebhookParse {
        if (!StripeSignature.verify(request.body, request.headers["stripe-signature"], webhookSecret, clock.instant().epochSecond, toleranceSeconds)) {
            return WebhookParse.Rejected
        }
        val root = try { Json.parseToJsonElement(request.body).jsonObject } catch (_: Exception) { return WebhookParse.Ignored }
        val type = root["type"]?.jsonPrimitive?.contentOrNull ?: return WebhookParse.Ignored
        val obj = (root["data"] as? JsonObject)?.get("object") as? JsonObject ?: return WebhookParse.Ignored
        val outcome = when (type) {
            "checkout.session.completed" -> if (obj["payment_status"]?.jsonPrimitive?.contentOrNull == "paid") WebhookOutcome.SUCCEEDED else return WebhookParse.Ignored
            "checkout.session.async_payment_succeeded" -> WebhookOutcome.SUCCEEDED
            "checkout.session.async_payment_failed" -> WebhookOutcome.DECLINED
            "checkout.session.expired" -> WebhookOutcome.EXPIRED
            else -> return WebhookParse.Ignored
        }
        val paymentId = obj["client_reference_id"]?.jsonPrimitive?.contentOrNull?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: return WebhookParse.Ignored
        val reference = obj["payment_intent"]?.jsonPrimitive?.contentOrNull ?: obj["id"]?.jsonPrimitive?.contentOrNull
        return WebhookParse.Verified(
            ProviderEvent(paymentId, outcome, reference, obj["amount_total"]?.jsonPrimitive?.longOrNull, obj["currency"]?.jsonPrimitive?.contentOrNull),
        )
    }
}
