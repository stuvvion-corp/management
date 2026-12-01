package org.stuvvion.management.payments.adapter.output.nuvei

import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import org.stuvvion.management.payments.application.port.output.CheckoutGateway
import org.stuvvion.management.payments.application.result.ProviderCheckout
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.service.MinorUnits
import org.stuvvion.management.payments.domain.service.ReturnUrl

/**
 * Nuvei Web Payment Page: no hay llamada HTTP; se construye una URL firmada a la que se redirige al cliente. El resultado llega por DMN.
 * El cobro se concilia por merchant_unique_id (= id del cobro). Nuvei no expira la página: el cobro queda PENDING hasta el DMN.
 */
class NuveiCheckoutGateway(private val config: NuveiConfig) : CheckoutGateway {
    override val provider = PaymentProvider.NUVEI

    override suspend fun createCheckout(payment: Payment, successUrl: String, cancelUrl: String, payerEmail: String?, expiresAt: Instant): ProviderCheckout {
        val amount = MinorUnits.toDecimal(payment.amountMinor, payment.currency)
        val itemName = payment.description.filter { it.isLetterOrDigit() || it == ' ' || it == '-' }.trim().take(MAX_ITEM_NAME).ifBlank { "STUVVION" }
        val timeStamp = STAMP.format(Instant.now().atOffset(ZoneOffset.UTC))
        val checksum = NuveiChecksums.request(
            config.secretKey, config.merchantId, payment.currency, amount, itemName, amount, "1", timeStamp, config.checksumIncludesItemName, config.hash,
        )
        val params = linkedMapOf(
            "merchant_id" to config.merchantId, "merchant_site_id" to config.merchantSiteId, "total_amount" to amount, "currency" to payment.currency,
            "item_name_1" to itemName, "item_amount_1" to amount, "item_quantity_1" to "1", "time_stamp" to timeStamp, "version" to VERSION,
            "user_token_id" to payment.organizationId.toString(), "country" to config.defaultCountry,
            "merchant_unique_id" to payment.id.toString(),
            "success_url" to ReturnUrl.withPayment(successUrl, payment.id), "pending_url" to ReturnUrl.withPayment(successUrl, payment.id),
            "error_url" to ReturnUrl.withPayment(cancelUrl, payment.id), "back_url" to ReturnUrl.withPayment(cancelUrl, payment.id),
            "notify_url" to config.notifyUrl,
        )
        (payerEmail ?: config.fallbackEmail)?.let { params["email"] = it }
        params["checksum"] = checksum
        val query = params.entries.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, Charsets.UTF_8) }
        return ProviderCheckout(null, config.paymentPageUrl + (if (config.paymentPageUrl.contains('?')) "&" else "?") + query)
    }

    private companion object {
        const val VERSION = "4.0.0"
        const val MAX_ITEM_NAME = 60
        val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd.HH:mm:ss")
    }
}
