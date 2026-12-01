package org.stuvvion.management.platformops

import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.stuvvion.management.integrations.domain.model.ChargeableInstall
import org.stuvvion.management.integrations.domain.model.CommercialTerms
import org.stuvvion.management.integrations.domain.model.PricingModel
import org.stuvvion.management.integrations.domain.service.IntegrationBilling

class IntegrationBillingTest {
    private val start = Instant.parse("2026-10-01T00:00:00Z")
    private val end = Instant.parse("2026-11-01T00:00:00Z")

    private fun install(model: PricingModel, rec: Long, activated: String, disabled: String? = null) = ChargeableInstall(
        UUID.randomUUID(), "stripe-sync", CommercialTerms(model, "USD", 0, rec, null, 0, 0), Instant.parse(activated), disabled?.let { Instant.parse(it) },
    )

    @Test fun `recurring fee is charged for a full month after activation`() {
        val charges = IntegrationBilling.recurring(listOf(install(PricingModel.RECURRING, 900, "2026-09-15T00:00:00Z")), start, end)
        assertEquals(1, charges.size); assertEquals(900L, charges.single().amountMinor)
    }

    @Test fun `the activation month is not billed again (covered by the activation payment)`() {
        assertTrue(IntegrationBilling.recurring(listOf(install(PricingModel.RECURRING, 900, "2026-10-15T00:00:00Z")), start, end).isEmpty())
    }

    @Test fun `disabled inside the period or non recurring models are not billed`() {
        assertTrue(IntegrationBilling.recurring(listOf(install(PricingModel.RECURRING, 900, "2026-09-01T00:00:00Z", "2026-10-20T00:00:00Z")), start, end).isEmpty())
        assertTrue(IntegrationBilling.recurring(listOf(install(PricingModel.ONE_TIME, 900, "2026-09-01T00:00:00Z")), start, end).isEmpty())
        assertTrue(IntegrationBilling.recurring(listOf(install(PricingModel.RECURRING, 0, "2026-09-01T00:00:00Z")), start, end).isEmpty())
    }

    @Test fun `still active after the period closes is billed`() {
        assertEquals(1, IntegrationBilling.recurring(listOf(install(PricingModel.RECURRING, 900, "2026-09-01T00:00:00Z", "2026-11-05T00:00:00Z")), start, end).size)
    }
}
