package org.stuvvion.management.privacy

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.stuvvion.management.privacy.application.command.RegisterBreachCommand
import org.stuvvion.management.privacy.application.command.RegisterSubjectRequestCommand
import org.stuvvion.management.privacy.application.command.TransitionSubjectRequestCommand
import org.stuvvion.management.privacy.application.command.UpdateBreachCommand
import org.stuvvion.management.privacy.application.port.output.BreachIncidentRepository
import org.stuvvion.management.privacy.application.port.output.DataSubjectRequestRepository
import org.stuvvion.management.privacy.application.service.BreachService
import org.stuvvion.management.privacy.application.service.DataSubjectRequestService
import org.stuvvion.management.privacy.application.service.PrivacyAudit
import org.stuvvion.management.privacy.application.service.PrivacySettings
import org.stuvvion.management.privacy.domain.model.BreachIncident
import org.stuvvion.management.privacy.domain.model.BreachSeverity
import org.stuvvion.management.privacy.domain.model.BreachStatus
import org.stuvvion.management.privacy.domain.model.DataSubjectRequest
import org.stuvvion.management.privacy.domain.model.RequestStatus
import org.stuvvion.management.privacy.domain.model.RequestType
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.support.PassThroughTx
import org.stuvvion.management.support.RecordingAudit

class PrivacyServicesTest {
    private val t0 = Instant.parse("2026-11-21T12:00:00Z")
    private var now = t0
    private val clock = object : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId?) = this
        override fun instant() = now
    }
    private val rec = RecordingAudit()
    private val audit = PrivacyAudit(rec)
    private val actor = Actor("admin-1", ActorType.PLATFORM_USER)
    private val settings = PrivacySettings(Duration.ofDays(15), Duration.ofHours(120))

    private class Requests : DataSubjectRequestRepository {
        val m = mutableMapOf<UUID, DataSubjectRequest>()
        override suspend fun insert(item: DataSubjectRequest) { m[item.id] = item }
        override suspend fun findById(id: UUID) = m[id]
        override suspend fun update(item: DataSubjectRequest) { m[item.id] = item }
        override suspend fun list(status: RequestStatus?, limit: Int) = m.values.filter { status == null || it.status == status }.take(limit)
    }

    private class Breaches : BreachIncidentRepository {
        val m = mutableMapOf<UUID, BreachIncident>()
        override suspend fun insert(item: BreachIncident) { m[item.id] = item }
        override suspend fun findById(id: UUID) = m[id]
        override suspend fun update(item: BreachIncident) { m[item.id] = item }
        override suspend fun list(limit: Int) = m.values.take(limit)
    }

    @Test fun `subject request gets a due date, flags overdue and needs a resolution to close`() = runTest {
        val svc = DataSubjectRequestService(Requests(), audit, PassThroughTx, clock, settings)
        val r = svc.register(actor, RegisterSubjectRequestCommand(RequestType.ERASURE, "titular@example.com", null, "Quiero borrar mis datos"), null)
        assertEquals(t0.plus(Duration.ofDays(15)), r.dueAt)
        assertFalse(r.isOverdue(now))
        now = t0.plus(Duration.ofDays(16))
        assertEquals(1, svc.list(null, overdueOnly = true, limit = 10).size)
        svc.transition(actor, r.id, TransitionSubjectRequestCommand(RequestStatus.IN_PROGRESS, null), null)
        assertFailsWith<InvalidInputException> { svc.transition(actor, r.id, TransitionSubjectRequestCommand(RequestStatus.COMPLETED, null), null) }
        val done = svc.transition(actor, r.id, TransitionSubjectRequestCommand(RequestStatus.COMPLETED, "Datos eliminados"), null)
        assertTrue(done.status.terminal)
        assertFailsWith<ConflictException> { svc.transition(actor, r.id, TransitionSubjectRequestCommand(RequestStatus.REJECTED, "x"), null) }
        assertTrue(rec.records.none { rr -> rr.metadata.values.any { it.contains("@") } }) // la auditoría no lleva el contacto del titular
    }

    @Test fun `breach gets the authority deadline and late notification is detectable`() = runTest {
        val svc = BreachService(Breaches(), audit, PassThroughTx, clock, settings)
        val b = svc.register(actor, RegisterBreachCommand("Acceso indebido", "Descripción", BreachSeverity.HIGH, null, listOf("email"), 10), null)
        assertEquals(t0.plus(Duration.ofHours(120)), b.authorityNotificationDueAt)
        now = t0.plus(Duration.ofHours(130))
        assertTrue(b.authorityDeadlineMissed(now))
        val u = svc.update(actor, b.id, UpdateBreachCommand(BreachStatus.NOTIFIED, "Contenida", "Credencial expuesta", true, false), null)
        assertFalse(u.authorityDeadlineMissed(now))
        assertEquals("true", rec.records.last().metadata["lateNotification"])
        assertFailsWith<ConflictException> { svc.update(actor, b.id, UpdateBreachCommand(BreachStatus.DETECTED, null, null, false, false), null) }
    }
}
