package org.stuvvion.management.payments.adapter.output.nuvei

import java.util.UUID
import org.stuvvion.management.payments.application.command.WebhookRequest
import org.stuvvion.management.payments.application.port.output.WebhookParser
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.ProviderEvent
import org.stuvvion.management.payments.domain.model.WebhookOutcome
import org.stuvvion.management.payments.domain.model.WebhookParse
import org.stuvvion.management.payments.domain.service.MinorUnits

/**
 * DMN de Nuvei. Se autentica con advanceResponseChecksum. Estados: Status APPROVED/SUCCESS (+ ppp_status OK) = pagado; DECLINED/ERROR = intento
 * rechazado (el cliente puede reintentar); PENDING/UPDATE = se ignoran. [VERIFICAR] método/formato de entrega del DMN y la semántica de SUCCESS.
 */
class NuveiWebhookParser(private val secretKey: String, private val hash: NuveiHash) : WebhookParser {
    override val provider = PaymentProvider.NUVEI

    override fun parse(request: WebhookRequest): WebhookParse {
        val p = request.params.mapKeys { it.key.lowercase() }
        val received = p["advanceresponsechecksum"] ?: return WebhookParse.Rejected
        if (secretKey.isBlank() || !NuveiChecksums.constantTimeEquals(NuveiChecksums.dmn(secretKey, p, hash), received)) return WebhookParse.Rejected

        val status = p["status"]?.uppercase() ?: return WebhookParse.Ignored
        val pppStatus = p["ppp_status"]?.uppercase()
        val outcome = when {
            (status == "APPROVED" || status == "SUCCESS") && (pppStatus == null || pppStatus == "OK") -> WebhookOutcome.SUCCEEDED
            status == "DECLINED" || status == "ERROR" || pppStatus == "FAIL" -> WebhookOutcome.DECLINED
            else -> return WebhookParse.Ignored
        }
        val paymentId = p["merchant_unique_id"]?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: return WebhookParse.Ignored
        val currency = p["currency"]
        val amount = p["totalamount"]?.let { a -> currency?.let { MinorUnits.toMinor(a, it) } }
        val reference = p["transactionid"]?.takeIf { it.isNotBlank() } ?: p["ppp_transactionid"]
        return WebhookParse.Verified(ProviderEvent(paymentId, outcome, reference, amount, currency))
    }
}
