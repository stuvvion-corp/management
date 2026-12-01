package org.stuvvion.management.platformops

import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.stuvvion.management.integrations.domain.model.ChargeableInstall
import org.stuvvion.management.integrations.domain.model.CommercialTerms
import org.stuvvion.management.integrations.domain.model.PricingModel
import org.stuvvion.management.integrations.domain.service.IntegrationBilling

class IntegrationUsageBillingTest {
    private val start = Instant.parse("2026-10-01T00:00:00Z")
    private val end = Instant.parse("2026-11-01T00:00:00Z")
    private val metric = "integration.sms-gateway.message"

    private fun install(price: Long = 5, included: Long = 100, activated: String = "2026-09-01T00:00:00Z", disabled: String? = null, model: PricingModel = PricingModel.USAGE) =
        ChargeableInstall(UUID.randomUUID(), "sms-gateway", CommercialTerms(model, "USD", 0, 0, "message", price, included), Instant.parse(activated), disabled?.let { Instant.parse(it) })

    private fun usage(i: ChargeableInstall, qty: String) = IntegrationBilling.usage(listOf(i), start, end, mapOf(metric to BigDecimal(qty)))

    @Test fun `only consumption above the included units is charged`() {
        val c = usage(install(), "250").single()
        assertEquals(750L, c.amountMinor); assertEquals(BigDecimal(150), c.quantity); assertEquals(5L, c.unitPriceMinor); assertEquals(metric, c.metric)
    }

    @Test fun `nothing is charged within the included units, without consumption or with a zero price`() {
        assertTrue(usage(install(), "100").isEmpty())
        assertTrue(IntegrationBilling.usage(listOf(install()), start, end, emptyMap()).isEmpty())
        assertTrue(usage(install(price = 0), "500").isEmpty())
    }

    @Test fun `fractional quantities round up to the minor unit`() {
        assertEquals(2L, usage(install(price = 3, included = 0), "0.5").single().amountMinor) // 1.5 -> 2
    }

    @Test fun `consumption counts in the activation month and when disabled mid period, but not before activation or after period`() {
        assertEquals(1, usage(install(activated = "2026-10-10T00:00:00Z"), "250").size)
        assertEquals(1, usage(install(disabled = "2026-10-20T00:00:00Z"), "250").size)
        assertTrue(usage(install(activated = "2026-11-02T00:00:00Z"), "250").isEmpty())
        assertTrue(usage(install(disabled = "2026-09-30T00:00:00Z"), "250").isEmpty())
    }

    @Test fun `other pricing models and other integrations' metrics are ignored`() {
        assertTrue(usage(install(model = PricingModel.RECURRING), "250").isEmpty())
        assertTrue(IntegrationBilling.usage(listOf(install()), start, end, mapOf("integration.other.message" to BigDecimal(999))).isEmpty())
    }
}
