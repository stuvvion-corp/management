package org.stuvvion.management.payments

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.web.reactive.function.client.WebClient
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiCardChargeGateway
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiConfig
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiHttp
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.WebhookOutcome
import org.stuvvion.management.shared.domain.exception.PaymentProviderException

class NuveiCardChargeGatewayTest {
    private val cfg = NuveiConfig("APP", "KEY", "https://l", "https://c", java.math.BigDecimal(15), null)
    private val gw = NuveiCardChargeGateway(NuveiHttp(WebClient.create(), cfg, Clock.fixed(Instant.parse("2026-12-21T12:00:00Z"), ZoneOffset.UTC)), cfg)
    private val payment = Payment.open(java.util.UUID.randomUUID(), PaymentProvider.NUVEI, PaymentPurpose.INVOICE, java.util.UUID.randomUUID(),
        java.util.UUID.randomUUID(), 11500, "USD", "STUVVION", Instant.parse("2026-12-21T12:00:00Z"))

    @Test fun `aprobado con status_detail 3`() {
        val r = gw.parse(200, """{"transaction":{"status":"success","status_detail":3,"id":"RB-1","authorization_code":"123456","amount":115.0}}""")
        assertEquals(WebhookOutcome.SUCCEEDED, r.outcome); assertEquals("RB-1", r.providerReference); assertEquals(11500L, r.amountMinor)
    }

    @Test fun `rechazado con status failure`() {
        assertEquals(WebhookOutcome.DECLINED, gw.parse(200, """{"transaction":{"status":"failure","status_detail":9,"id":"RB-2","message":"Rechazada"}}""").outcome)
    }

    @Test fun `reto 3DS queda pendiente`() {
        val r = gw.parse(200, """{"transaction":{"status":"pending","status_detail":35,"id":"RB-3"}}""")
        assertNull(r.outcome); assertEquals("3ds_challenge_required", r.message)
    }

    @Test fun `error 4xx sin transaccion se rechaza y 5xx es fallo del proveedor`() {
        assertEquals(WebhookOutcome.DECLINED, gw.parse(400, """{"error":{"type":"Card not found"}}""").outcome)
        assertThrows(PaymentProviderException::class.java) { gw.parse(502, "bad gateway") }
    }

    @Test fun `el cuerpo lleva token, referencia e IVA y nunca datos de tarjeta`() {
        val body = gw.buildBody(payment, "tok_abc", "org-1", "a@b.com")
        assertTrue(body.contains("\"token\":\"tok_abc\"")); assertTrue(body.contains(payment.id.toString())); assertTrue(body.contains("\"vat\":15.0"))
        assertTrue(!body.contains("number") && !body.contains("cvc"))
    }
}
