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
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiAuth
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiCheckoutGateway
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiConfig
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

    // ---- Nuvei Ecuador (Paymentez) ----
    private val appCode = "TESTAPP-EC-SERVER"
    private val appKey = "test-app-key"
    private fun webhook(status: Int = 1, detail: Int = 3, amount: String = "15.0", tamper: Boolean = false, code: String = appCode, devRef: String = pid.toString()): WebhookRequest {
        val stoken = NuveiAuth.stoken("RB-1", appCode, "org-1", appKey)
        val body = """{"transaction":{"status":$status,"status_detail":$detail,"id":"RB-1","dev_reference":"$devRef","amount":"${if (tamper) "1.0" else amount}",
            "authorization_code":"123456","stoken":"${if (tamper) "0".repeat(32) else stoken}","application_code":"$code"},"user":{"id":"org-1","email":"a@b.com"}}"""
        return WebhookRequest(emptyMap(), emptyMap(), body)
    }
    private val nuvei = NuveiWebhookParser(appCode, appKey)

    @Test fun `nuvei approved webhook is verified and amount converted to minor units`() {
        val r = nuvei.parse(webhook()) as WebhookParse.Verified
        assertEquals(WebhookOutcome.SUCCEEDED, r.event.outcome); assertEquals(1500L, r.event.amountMinor); assertEquals(pid, r.event.paymentId)
        assertEquals("RB-1", r.event.providerReference)
    }

    @Test fun `nuvei rejected and expired are soft outcomes, reversals are reported and pending is ignored`() {
        assertEquals(WebhookOutcome.DECLINED, (nuvei.parse(webhook(status = 4, detail = 9)) as WebhookParse.Verified).event.outcome)
        assertEquals(WebhookOutcome.EXPIRED, (nuvei.parse(webhook(status = 5, detail = 14)) as WebhookParse.Verified).event.outcome)
        assertEquals(WebhookOutcome.REVERSED, (nuvei.parse(webhook(status = 2, detail = 7)) as WebhookParse.Verified).event.outcome)
        assertEquals(WebhookOutcome.REVERSED, (nuvei.parse(webhook(status = 2, detail = 29)) as WebhookParse.Verified).event.outcome)
        assertEquals(WebhookParse.Ignored, nuvei.parse(webhook(status = 1, detail = 34)))
        assertEquals(WebhookParse.Ignored, nuvei.parse(webhook(status = 0, detail = 0)))
        assertEquals(WebhookParse.Ignored, nuvei.parse(webhook(status = 1, detail = 2)))
    }

    @Test fun `nuvei rejects bad stoken, wrong application code, wrong key and garbage`() {
        assertEquals(WebhookParse.Rejected, nuvei.parse(webhook(tamper = true)))
        assertEquals(WebhookParse.Rejected, nuvei.parse(webhook(code = "OTHER")))
        assertEquals(WebhookParse.Rejected, NuveiWebhookParser(appCode, "other-key").parse(webhook()))
        assertEquals(WebhookParse.Rejected, nuvei.parse(WebhookRequest(emptyMap(), emptyMap(), "not json")))
        assertEquals(WebhookParse.Rejected, nuvei.parse(WebhookRequest(emptyMap(), emptyMap(), "")))
    }

    @Test fun `nuvei approved without a readable amount or payment reference is not applied`() {
        assertEquals(WebhookParse.Ignored, nuvei.parse(webhook(amount = "abc")))
        assertEquals(WebhookParse.Ignored, nuvei.parse(webhook(devRef = "not-a-uuid")))
    }

    @Test fun `nuvei accepts the HMAC stoken of new accounts`() {
        // Ejemplo publicado por Paymentez para el algoritmo nuevo.
        assertEquals("6ce8b2b742cf4d99462b19146ee98a7e340f8ff92586416dba4f02bc88ddf9a1", NuveiAuth.hmacStoken("123", "HF", "123456", "2GYx7SdjmbucLKE924JVFcmCl8t6nB"))
        val legacy = NuveiAuth.stoken("RB-1", appCode, "org-1", appKey)
        val signed = webhook().body.replace(legacy, NuveiAuth.hmacStoken("RB-1", appCode, "org-1", appKey))
        assertEquals(WebhookOutcome.SUCCEEDED, (nuvei.parse(WebhookRequest(emptyMap(), emptyMap(), signed)) as WebhookParse.Verified).event.outcome)
        assertEquals(WebhookParse.Rejected, nuvei.parse(WebhookRequest(emptyMap(), emptyMap(), webhook().body.replace(legacy, "0".repeat(64)))))
    }

    /** Con 5xx Nuvei deja de reintentar y el pago del plan se perdería: un fallo nuestro responde 409. */
    @Test fun `nuvei gets the status codes it documents`() = kotlinx.coroutines.runBlocking {
        fun controller(result: () -> org.stuvvion.management.payments.application.result.WebhookResult) =
            org.stuvvion.management.payments.adapter.input.web.controller.PaymentWebhookController(object : org.stuvvion.management.payments.application.port.input.ProcessWebhook {
                override suspend fun process(provider: org.stuvvion.management.payments.domain.model.PaymentProvider, request: WebhookRequest) = result()
            })
        assertEquals(200, controller { org.stuvvion.management.payments.application.result.WebhookResult.PROCESSED }.nuvei("{}").statusCode.value())
        assertEquals(203, controller { org.stuvvion.management.payments.application.result.WebhookResult.REJECTED }.nuvei("{}").statusCode.value())
        assertEquals(409, controller { error("database down") }.nuvei("{}").statusCode.value())
    }

    @Test fun `nuvei stoken and auth token follow the documented formulas`() {
        // Ejemplo de la documentación: md5("123_HF_123456_2GYx7SdjmbucLKE924JVFcmCl8t6nB")
        assertEquals("e242e78ae5f1ed162966f0eacaa0af01", NuveiAuth.stoken("123", "HF", "123456", "2GYx7SdjmbucLKE924JVFcmCl8t6nB"))
        val decoded = String(java.util.Base64.getDecoder().decode(NuveiAuth.token("APP", "KEY", 1700000000L)))
        assertEquals("APP;1700000000;" + NuveiAuth.sha256Hex("KEY1700000000"), decoded)
    }

    @Test fun `nuvei link to pay body carries reference, vat split and return urls`() {
        val cfg = NuveiConfig(appCode, appKey, "https://l", "https://c", java.math.BigDecimal(15), null)
        val payment = org.stuvvion.management.payments.domain.model.Payment.open(
            pid, org.stuvvion.management.payments.domain.model.PaymentProvider.NUVEI, org.stuvvion.management.payments.api.model.PaymentPurpose.entries.first(),
            UUID.randomUUID(), UUID.randomUUID(), 11500, "USD", "Plan Starter", now,
        )
        val body = NuveiCheckoutGateway(org.stuvvion.management.payments.adapter.output.nuvei.NuveiHttp(org.springframework.web.reactive.function.client.WebClient.builder().build(), cfg, clock), cfg)
            .buildBody(payment, "https://app/ok", "https://app/ko", "a@b.com", 3600)
        listOf("\"dev_reference\":\"$pid\"", "\"amount\":115.0", "\"taxable_amount\":100.0", "\"vat\":15.0", "\"currency\":\"USD\"", "\"expiration_time\":3600", "\"email\":\"a@b.com\"")
            .forEach { assertTrue(body.contains(it), "missing $it in body") }
    }

    // ---- importes ----
    @Test fun `minor units conversion`() {
        assertEquals("15.00", MinorUnits.toDecimal(1500, "USD")); assertEquals("5", MinorUnits.toDecimal(5, "JPY")); assertEquals("1.234", MinorUnits.toDecimal(1234, "KWD"))
        assertEquals(1500L, MinorUnits.toMinor("15", "USD")); assertEquals(1050L, MinorUnits.toMinor("10.5", "USD"))
        assertNull(MinorUnits.toMinor("10.555", "USD")); assertNull(MinorUnits.toMinor("abc", "USD"))
    }
}
