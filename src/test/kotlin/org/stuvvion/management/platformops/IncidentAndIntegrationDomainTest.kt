package org.stuvvion.management.platformops

import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.stuvvion.management.incidents.domain.model.Incident
import org.stuvvion.management.incidents.domain.model.IncidentSource
import org.stuvvion.management.incidents.domain.model.IncidentStatus
import org.stuvvion.management.incidents.domain.model.Severity
import org.stuvvion.management.incidents.domain.service.AlertSeverityMapper
import org.stuvvion.management.integrations.domain.model.CommercialTerms
import org.stuvvion.management.integrations.domain.model.InstallStatus
import org.stuvvion.management.integrations.domain.model.Integration
import org.stuvvion.management.integrations.domain.model.IntegrationInstall
import org.stuvvion.management.integrations.domain.model.PricingModel
import org.stuvvion.management.notifications.domain.model.DevicePlatform
import org.stuvvion.management.notifications.domain.model.PushDevice
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException

class IncidentAndIntegrationDomainTest {
    private val now = Instant.parse("2026-11-14T10:00:00Z")

    private fun incident(sev: Severity = Severity.SEV1) =
        Incident.open(UUID.randomUUID(), "API caída", null, sev, "stuvgraph", null, IncidentSource.MANUAL, null, "ops", now)

    @Test fun `workflow allows the normal path and forbids shortcuts`() {
        val i = incident().transition(IncidentStatus.ACK, now).transition(IncidentStatus.INVESTIGATING, now)
            .transition(IncidentStatus.MITIGATED, now).transition(IncidentStatus.RESOLVED, now)
        assertEquals(now, i.resolvedAt)
        assertThrows(ConflictException::class.java) { incident().transition(IncidentStatus.CLOSED, now) }
        assertThrows(ConflictException::class.java) { i.transition(IncidentStatus.OPEN, now) }
    }

    @Test fun `reopening clears resolvedAt and a closed incident is final`() {
        val resolved = incident().transition(IncidentStatus.RESOLVED, now)
        assertNull(resolved.transition(IncidentStatus.INVESTIGATING, now).resolvedAt)
        val closed = resolved.transition(IncidentStatus.CLOSED, now)
        assertThrows(ConflictException::class.java) { closed.transition(IncidentStatus.INVESTIGATING, now) }
        assertThrows(ConflictException::class.java) { closed.assign("dev", now) }
    }

    @Test fun `only SEV1 and SEV2 page and alert labels map predictably`() {
        assertTrue(Severity.SEV1.pages && Severity.SEV2.pages)
        assertFalse(Severity.SEV3.pages || Severity.SEV4.pages)
        assertEquals(Severity.SEV1, AlertSeverityMapper.map("critical"))
        assertEquals(Severity.SEV3, AlertSeverityMapper.map("lo-que-sea"))
        assertEquals(Severity.SEV3, AlertSeverityMapper.map(null))
    }

    private fun terms(model: PricingModel, act: Long = 0, rec: Long = 0, unit: String? = null) =
        CommercialTerms(model, "USD", act, rec, unit, 0, 0)

    private fun integration(t: CommercialTerms) =
        Integration.create(UUID.randomUUID(), "stripe-sync", "Stripe", null, setOf("stuvcommerce"), t, null, now)

    @Test fun `free integrations cannot carry fees and usage pricing needs a unit`() {
        assertThrows(InvalidInputException::class.java) { integration(terms(PricingModel.FREE, act = 100)) }
        assertThrows(InvalidInputException::class.java) { integration(terms(PricingModel.USAGE)) }
        integration(terms(PricingModel.USAGE, unit = "request"))
    }

    @Test fun `payment is required only when there is something to charge`() {
        assertFalse(terms(PricingModel.FREE).requiresPayment)
        assertFalse(terms(PricingModel.USAGE, unit = "x").requiresPayment)
        assertTrue(terms(PricingModel.ONE_TIME, act = 500).requiresPayment)
        assertTrue(terms(PricingModel.RECURRING, rec = 900).requiresPayment)
    }

    @Test fun `compatibility is per application`() {
        val i = integration(terms(PricingModel.FREE))
        assertTrue(i.isCompatibleWith("stuvcommerce"))
        assertFalse(i.isCompatibleWith("stuvgraph"))
    }

    @Test fun `install activates only after confirmed payment and can be disabled once`() {
        val i = integration(terms(PricingModel.ONE_TIME, act = 500))
        val req = IntegrationInstall.request(UUID.randomUUID(), i, UUID.randomUUID(), "stuvcommerce", "u", now)
        assertThrows(ConflictException::class.java) { req.confirmPayment("ref", now) } // REQUESTED, no PENDING_PAYMENT
        val pending = req.copy(status = InstallStatus.PENDING_PAYMENT)
        val active = pending.confirmPayment("ref-1", now)
        assertEquals(InstallStatus.ACTIVE, active.status)
        val off = active.disable(now)
        assertEquals(InstallStatus.DISABLED, off.status)
        assertThrows(ConflictException::class.java) { off.disable(now) }
    }

    @Test fun `device tokens and severities are validated`() {
        assertThrows(InvalidInputException::class.java) { PushDevice.register(UUID.randomUUID(), "u", DevicePlatform.IOS, "corto", null, null, now) }
        assertThrows(InvalidInputException::class.java) { PushDevice.register(UUID.randomUUID(), "u", DevicePlatform.IOS, "x".repeat(40), null, 9, now) }
        assertEquals(2, PushDevice.register(UUID.randomUUID(), "u", DevicePlatform.ANDROID, "x".repeat(40), null, null, now).minSeverity)
    }
}
