package org.stuvvion.management.plans

import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.stuvvion.management.plans.domain.model.BillingPeriod
import org.stuvvion.management.plans.domain.model.ChargeType
import org.stuvvion.management.plans.domain.model.Plan
import org.stuvvion.management.plans.domain.model.PlanKey
import org.stuvvion.management.plans.domain.model.PlanVersion
import org.stuvvion.management.plans.domain.model.PlanVersionStatus
import org.stuvvion.management.plans.domain.model.PlanVisibility
import org.stuvvion.management.plans.domain.model.Price
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException

class PlanDomainTest {
    private val now = Instant.parse("2026-01-01T00:00:00Z")
    private val price = Price("USD", 1000, ChargeType.RECURRING, BillingPeriod.MONTH)
    private fun draft(by: String = "alice") = PlanVersion.draft(UUID.randomUUID(), UUID.randomUUID(), 1, price, emptyList(), by, now)

    @Test
    fun `el autor no puede aprobar su propio borrador`() {
        assertThrows(ConflictException::class.java) { draft("alice").published("alice", true, now) }
    }

    @Test
    fun `otro aprobador publica y queda registrado`() {
        val v = draft("alice").published("bob", true, now)
        assertEquals(PlanVersionStatus.PUBLISHED, v.status)
        assertEquals("bob", v.approvedBy)
    }

    @Test
    fun `una version publicada no se edita ni se vuelve a publicar`() {
        val v = draft("alice").published("bob", true, now)
        assertThrows(ConflictException::class.java) { v.withDraftContent(price, emptyList(), "bob", now) }
        assertThrows(ConflictException::class.java) { v.published("carol", true, now) }
    }

    @Test
    fun `solo se retira lo publicado`() {
        assertThrows(ConflictException::class.java) { draft().retired("bob", now) }
    }

    @Test
    fun `un plan privado exige organizacion`() {
        assertThrows(InvalidInputException::class.java) {
            Plan.create(UUID.randomUUID(), "cms", PlanKey.of("acme-ent"), "Acme", PlanVisibility.PRIVATE, null, "alice", now)
        }
    }

    @Test
    fun `precio invalido se rechaza`() {
        assertThrows(InvalidInputException::class.java) { Price("usd", 1, ChargeType.ONE_TIME, null) }
        assertThrows(InvalidInputException::class.java) { Price("USD", -1, ChargeType.ONE_TIME, null) }
        assertThrows(InvalidInputException::class.java) { Price("USD", 1, ChargeType.RECURRING, null) }
    }
}
