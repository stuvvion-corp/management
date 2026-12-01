package org.stuvvion.management

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.stuvvion.management.organizations.application.command.CreateOrganizationCommand
import org.stuvvion.management.organizations.application.query.ListOrganizationsQuery
import org.stuvvion.management.organizations.application.service.OrganizationService
import org.stuvvion.management.organizations.domain.model.OrganizationStatus
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.support.FakeStore
import org.stuvvion.management.support.PassThroughTx
import org.stuvvion.management.support.RecordingAudit

class OrganizationServiceTest {
    private val actor = Actor("admin-1", ActorType.PLATFORM_USER)
    private val store = FakeStore()
    private val audit = RecordingAudit()
    private val clock = Clock.fixed(Instant.parse("2026-11-07T11:00:00Z"), ZoneOffset.UTC)
    private val service = OrganizationService(store, store, audit, PassThroughTx, clock)

    @Test
    fun `crear guarda y audita con el actor real`() = runTest {
        val org = service.create(CreateOrganizationCommand("acme", " Acme S.A. "), actor, "corr-1")
        assertEquals("Acme S.A.", org.name)
        assertEquals("organization.create", audit.records.single().action)
        assertEquals("admin-1", audit.records.single().actor.id)
        assertEquals("corr-1", audit.records.single().correlationId)
    }

    @Test
    fun `slug duplicado es conflicto y no audita exito`() = runTest {
        service.create(CreateOrganizationCommand("acme", "A"), actor, null)
        assertThrows(ConflictException::class.java) {
            kotlinx.coroutines.runBlocking { service.create(CreateOrganizationCommand("acme", "B"), actor, null) }
        }
        assertEquals(1, audit.records.size)
    }

    @Test
    fun `entrada maliciosa se rechaza en el dominio`() = runTest {
        assertThrows(InvalidInputException::class.java) {
            kotlinx.coroutines.runBlocking { service.create(CreateOrganizationCommand("x'; DROP TABLE a;--", "n"), actor, null) }
        }
        assertTrue(store.rows.isEmpty())
    }

    @Test
    fun `cambio de estado exige version vigente y expulsa la cache`() = runTest {
        val org = service.create(CreateOrganizationCommand("acme", "A"), actor, null)
        assertThrows(ConflictException::class.java) {
            kotlinx.coroutines.runBlocking { service.change(org.id, OrganizationStatus.SUSPENDED, 99, actor, null) }
        }
        val updated = service.change(org.id, OrganizationStatus.SUSPENDED, 0, actor, null)
        assertEquals(OrganizationStatus.SUSPENDED, updated.status)
        assertEquals(listOf(org.id), store.evicted)
        assertEquals("organization.status.suspended", audit.records.last().action)
    }

    @Test
    fun `listado devuelve cursor solo si hay mas paginas`() = runTest {
        repeat(3) { service.create(CreateOrganizationCommand("org-$it", "O$it"), actor, null) }
        val first = service.list(ListOrganizationsQuery(null, null, 2))
        assertEquals(2, first.items.size)
        assertNotNull(first.next)
        assertNull(service.list(ListOrganizationsQuery(null, null, 10)).next)
    }
}
