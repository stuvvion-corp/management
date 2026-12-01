package org.stuvvion.management.payments

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiChecksums
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiHash
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiWebhookParser
import org.stuvvion.management.payments.adapter.output.stripe.StripeSignature
import org.stuvvion.management.payments.adapter.output.stripe.StripeWebhookParser
import org.stuvvion.management.payments.application.command.WebhookRequest
import org.stuvvion.management.payments.domain.model.WebhookOutcome
import org.stuvvion.management.payments.domain.model.WebhookParse
import org.stuvvion.management.payments.domain.service.MinorUnits

class PaymentProvidersTest {
    private val now = Instant.parse("2026-11-16T12:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val pid = UUID.fromString("0190a1b2-0000-7000-8000-000000000001")

    // ---- Stripe ----
    private val whsec = "whsec_test_secret"
    private fun stripeBody(type: String, paid: String = "paid") =
        """{"id":"evt_1","type":"$type","data":{"object":{"id":"cs_1","client_reference_id":"$pid","payment_status":"$paid","amount_total":1500,"currency":"usd","payment_intent":"pi_9"}}}"""

    private fun signed(body: String, t: Long = now.epochSecond, secret: String = whsec) =
        WebhookRequest(mapOf("stripe-signature" to "t=$t,v1=${StripeSignature.hmacHex(secret, "$t.$body")}"), emptyMap(), body)

    private val stripe = StripeWebhookParser(whsec, 300, clock)

    @Test fun `stripe paid session is verified and mapped`() {
        val r = stripe.parse(signed(stripeBody("checkout.session.completed"))) as WebhookParse.Verified
        assertEquals(WebhookOutcome.SUCCEEDED, r.event.outcome); assertEquals(pid, r.event.paymentId)
        assertEquals(1500L, r.event.amountMinor); assertEquals("pi_9", r.event.providerReference)
    }

    @Test fun `stripe unpaid completed is ignored, expired and async failure map correctly`() {
        assertEquals(WebhookParse.Ignored, stripe.parse(signed(stripeBody("checkout.session.completed", "unpaid"))))
        assertEquals(WebhookOutcome.EXPIRED, ((stripe.parse(signed(stripeBody("checkout.session.expired"))) as WebhookParse.Verified).event.outcome))
        assertEquals(WebhookOutcome.DECLINED, ((stripe.parse(signed(stripeBody("checkout.session.async_payment_failed"))) as WebhookParse.Verified).event.outcome))
        assertEquals(WebhookParse.Ignored, stripe.parse(signed(stripeBody("customer.created"))))
    }

    @Test fun `stripe rejects bad signature, tampered body, old timestamp and missing header`() {
        val body = stripeBody("checkout.session.completed")
        assertEquals(WebhookParse.Rejected, stripe.parse(signed(body, secret = "other")))
        assertEquals(WebhookParse.Rejected, stripe.parse(signed(body).copy(body = body.replace("1500", "1"))))
        assertEquals(WebhookParse.Rejected, stripe.parse(signed(body, t = now.epochSecond - 301)))
        assertEquals(WebhookParse.Rejected, stripe.parse(WebhookRequest(emptyMap(), emptyMap(), body)))
    }

    @Test fun `stripe accepts any matching v1 among several (secret rotation)`() {
        val body = stripeBody("checkout.session.completed"); val t = now.epochSecond
        val h = "t=$t,v1=${"0".repeat(64)},v1=${StripeSignature.hmacHex(whsec, "$t.$body")}"
        assertTrue(StripeSignature.verify(body, h, whsec, t, 300))
        assertFalse(StripeSignature.verify(body, "t=$t,v1=${"0".repeat(64)}", whsec, t, 300))
    }

    // ---- Nuvei ----
    private val secret = "nuvei-secret"
    private val hash = NuveiHash("SHA-256")
    private fun dmn(status: String = "APPROVED", ppp: String = "OK", amount: String = "15.00", tamper: Boolean = false): WebhookRequest {
        val p = mutableMapOf(
            "totalAmount" to amount, "currency" to "USD", "responseTimeStamp" to "2026-11-16.12:00:00", "PPP_TransactionID" to "777",
            "Status" to status, "ppp_status" to ppp, "productId" to "", "merchant_unique_id" to pid.toString(), "TransactionID" to "T-1",
        )
        p["advanceResponseChecksum"] = NuveiChecksums.dmn(secret, p.mapKeys { it.key.lowercase() }, hash)
        if (tamper) p["totalAmount"] = "1.00"
        return WebhookRequest(emptyMap(), p, "")
    }
    private val nuvei = NuveiWebhookParser(secret, hash)

    @Test fun `nuvei approved dmn is verified and amount converted to minor units`() {
        val r = nuvei.parse(dmn()) as WebhookParse.Verified
        assertEquals(WebhookOutcome.SUCCEEDED, r.event.outcome); assertEquals(1500L, r.event.amountMinor); assertEquals(pid, r.event.paymentId)
        assertEquals("T-1", r.event.providerReference)
    }

    @Test fun `nuvei declined is a soft failure, pending is ignored`() {
        assertEquals(WebhookOutcome.DECLINED, (nuvei.parse(dmn("DECLINED", "FAIL")) as WebhookParse.Verified).event.outcome)
        assertEquals(WebhookParse.Ignored, nuvei.parse(dmn("PENDING", "Pending")))
    }

    @Test fun `nuvei rejects tampered amount, wrong secret and missing checksum`() {
        assertEquals(WebhookParse.Rejected, nuvei.parse(dmn(tamper = true)))
        assertEquals(WebhookParse.Rejected, NuveiWebhookParser("other", hash).parse(dmn()))
        assertEquals(WebhookParse.Rejected, nuvei.parse(WebhookRequest(emptyMap(), emptyMap(), "")))
    }

    @Test fun `nuvei dmn checksum follows documented field order`() {
        val p = mapOf("totalamount" to "15.00", "currency" to "USD", "responsetimestamp" to "ts", "ppp_transactionid" to "777", "status" to "APPROVED", "productid" to "")
        assertEquals(hash.hex("nuvei-secret" + "15.00" + "USD" + "ts" + "777" + "APPROVED" + ""), NuveiChecksums.dmn("nuvei-secret", p, hash))
    }

    // ---- importes ----
    @Test fun `minor units conversion`() {
        assertEquals("15.00", MinorUnits.toDecimal(1500, "USD")); assertEquals("5", MinorUnits.toDecimal(5, "JPY")); assertEquals("1.234", MinorUnits.toDecimal(1234, "KWD"))
        assertEquals(1500L, MinorUnits.toMinor("15", "USD")); assertEquals(1050L, MinorUnits.toMinor("10.5", "USD"))
        assertNull(MinorUnits.toMinor("10.555", "USD")); assertNull(MinorUnits.toMinor("abc", "USD"))
    }
}
