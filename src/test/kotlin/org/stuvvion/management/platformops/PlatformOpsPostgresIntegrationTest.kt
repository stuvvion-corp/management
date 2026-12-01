package org.stuvvion.management.platformops

import io.r2dbc.spi.ConnectionFactories
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.test.assertFails
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.stuvvion.management.approvals.adapter.output.persistence.R2dbcApprovalRepository
import org.stuvvion.management.approvals.domain.model.ApprovalRequest
import org.stuvvion.management.impersonation.adapter.output.persistence.R2dbcImpersonationRepository
import org.stuvvion.management.impersonation.domain.model.ImpersonationSession
import org.stuvvion.management.incidents.adapter.output.persistence.R2dbcIncidentRepository
import org.stuvvion.management.incidents.domain.model.Incident
import org.stuvvion.management.incidents.domain.model.IncidentEvent
import org.stuvvion.management.incidents.domain.model.IncidentEventType
import org.stuvvion.management.incidents.domain.model.IncidentSource
import org.stuvvion.management.incidents.domain.model.IncidentStatus
import org.stuvvion.management.incidents.domain.model.Severity
import org.stuvvion.management.integrations.adapter.output.persistence.R2dbcChargeableInstallReader
import org.stuvvion.management.integrations.adapter.output.persistence.R2dbcInstallEventStore
import org.stuvvion.management.integrations.adapter.output.persistence.R2dbcInstallRepository
import org.stuvvion.management.integrations.adapter.output.persistence.R2dbcIntegrationRepository
import org.stuvvion.management.integrations.domain.model.CommercialTerms
import org.stuvvion.management.integrations.domain.model.InstallEventType
import org.stuvvion.management.integrations.domain.model.InstallStatus
import org.stuvvion.management.integrations.domain.model.Integration
import org.stuvvion.management.integrations.domain.model.IntegrationInstall
import org.stuvvion.management.integrations.domain.model.PricingModel
import org.stuvvion.management.integrations.domain.service.IntegrationBilling
import org.stuvvion.management.notifications.adapter.output.persistence.R2dbcDeviceRepository
import org.stuvvion.management.notifications.adapter.output.persistence.R2dbcNotificationOutbox
import org.stuvvion.management.notifications.domain.model.DevicePlatform
import org.stuvvion.management.notifications.domain.model.PushDevice
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.testcontainers.postgresql.PostgreSQLContainer

/** Requires Docker (./gradlew integrationTest). Covers partial indexes, CHECK constraints, triggers and SKIP LOCKED. */
@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PlatformOpsPostgresIntegrationTest {
    private val pg = PostgreSQLContainer("postgres:17-alpine")
    private lateinit var db: DatabaseClient
    private val now: Instant = Instant.parse("2026-11-14T10:00:00Z").truncatedTo(ChronoUnit.MICROS)

    @BeforeAll
    fun start() {
        pg.start()
        Flyway.configure().dataSource(pg.jdbcUrl, pg.username, pg.password).load().migrate()
        db = DatabaseClient.create(
            ConnectionFactories.get("r2dbc:postgresql://${pg.username}:${pg.password}@${pg.host}:${pg.firstMappedPort}/${pg.databaseName}"),
        )
    }

    @AfterAll
    fun stop() = pg.stop()

    @BeforeEach
    fun clean() = runTest {
        db.sql("DELETE FROM notifications.outbox").fetch().awaitRowsUpdated()
        db.sql("DELETE FROM notifications.device").fetch().awaitRowsUpdated()
    }

    /** Inline, so the block can call suspend functions from the enclosing runTest. */
    private inline fun assertConflict(block: () -> Unit) {
        val failure = runCatching(block).exceptionOrNull()
        assertTrue(failure is ConflictException, "expected ConflictException but was $failure")
    }

    private fun incident(fingerprint: String?) =
        Incident.open(UUID.randomUUID(), "Alert", null, Severity.SEV2, "stuvgraph", null, IncidentSource.ALERTMANAGER, fingerprint, "am", now)

    @Test
    fun `an open incident per fingerprint, and a resolved one frees the fingerprint`() = runTest {
        val repo = R2dbcIncidentRepository(db)
        val first = incident("fp-1")
        assertTrue(repo.insert(first))
        assertFalse(repo.insert(incident("fp-1"))) // ON CONFLICT DO NOTHING, without aborting the transaction
        assertEquals(first.id, repo.findOpenByFingerprint("fp-1")?.id)
        repo.update(first.transition(IncidentStatus.RESOLVED, now), 0)
        assertTrue(repo.insert(incident("fp-1")))
    }

    @Test
    fun `incident timeline is append only`() = runTest {
        val repo = R2dbcIncidentRepository(db)
        val incident = incident(null)
        repo.insert(incident)
        val event = IncidentEvent(UUID.randomUUID(), incident.id, IncidentEventType.COMMENT, "ops", "hello", null, null, now)
        repo.appendEvent(event)
        assertEquals(1, repo.events(incident.id, 10).size)
        assertFails { db.sql("UPDATE incidents.incident_event SET body = 'x'").fetch().awaitRowsUpdated() }
        assertFails { db.sql("DELETE FROM incidents.incident_event").fetch().awaitRowsUpdated() }
    }

    @Test
    fun `concurrent dispatchers never claim the same notification`() = runTest {
        val devices = R2dbcDeviceRepository(db)
        val outbox = R2dbcNotificationOutbox(db)
        repeat(20) { n ->
            devices.upsertByToken(
                PushDevice.register(UUID.randomUUID(), "u$n", DevicePlatform.ANDROID, "token-$n-".padEnd(40, 'x'), null, 2, now),
            )
        }
        assertEquals(20L, outbox.enqueueForSeverity(1, "t", "b", mapOf("k" to "v"), now))
        val claimed = (1..4)
            .map { async { outbox.claimDue(now, 20, now.plus(Duration.ofMinutes(2))).map { it.id } } }
            .awaitAll()
            .flatten()
        assertEquals(20, claimed.size)
        assertEquals(20, claimed.toSet().size) // no duplicates across "replicas"
        assertTrue(outbox.claimDue(now, 20, now.plus(Duration.ofMinutes(2))).isEmpty()) // leased rows are not claimed again
    }

    @Test
    fun `severity threshold decides who is notified`() = runTest {
        val devices = R2dbcDeviceRepository(db)
        val outbox = R2dbcNotificationOutbox(db)
        devices.upsertByToken(PushDevice.register(UUID.randomUUID(), "a", DevicePlatform.IOS, "x".repeat(40), null, 1, now))
        devices.upsertByToken(PushDevice.register(UUID.randomUUID(), "b", DevicePlatform.IOS, "y".repeat(40), null, 3, now))
        assertEquals(2L, outbox.enqueueForSeverity(1, "t", "b", emptyMap(), now))
        assertEquals(1L, outbox.enqueueForSeverity(3, "t", "b", emptyMap(), now)) // only the device with threshold 3
    }

    @Test
    fun `database also enforces four eyes`() = runTest {
        val repo = R2dbcApprovalRepository(db)
        val approval = ApprovalRequest.create(
            UUID.randomUUID(), "plan.publish", "plan", "p1", null, "alice", "publish annual plan", Duration.ofMinutes(30), now,
        )
        repo.insert(approval)
        assertFails {
            db.sql("UPDATE approvals.approval_request SET status = 'APPROVED', decided_by = requested_by WHERE id = :id")
                .bind("id", approval.id)
                .fetch().awaitRowsUpdated()
        }
        assertEquals(approval.id, repo.update(approval.decide(true, "bob", null, now), 0)?.id)
        assertEquals(null, repo.update(approval.decide(true, "carol", null, now), 0)) // stale version: optimistic locking
    }

    @Test
    fun `one active impersonation per administrator`() = runTest {
        val repo = R2dbcImpersonationRepository(db)
        fun session(user: String, hash: String) = ImpersonationSession.start(
            UUID.randomUUID(), "admin-9", user, UUID.randomUUID(), "stuvgraph", "support ticket 1", 10, hash, null, null, now,
        )
        val first = session("u1", "h1")
        repo.insert(first)
        assertConflict { repo.insert(session("u2", "h2")) }
        repo.close(first.end("admin-9", now))
        repo.insert(session("u3", "h3"))
    }

    @Test
    fun `live install uniqueness, lifecycle events and recurring charges query`() = runTest {
        val integrations = R2dbcIntegrationRepository(db)
        val installs = R2dbcInstallRepository(db)
        val events = R2dbcInstallEventStore(db)
        val charges = R2dbcChargeableInstallReader(db)

        val terms = CommercialTerms(PricingModel.RECURRING, "USD", 500, 900, null, 0, 0)
        val integration = integrations.insert(
            Integration.create(
                UUID.randomUUID(), "int-${UUID.randomUUID().toString().take(8)}", "Demo", null, setOf("stuvcommerce"), terms, null, now,
            ),
        )
        val org = UUID.randomUUID()
        val activated = Instant.parse("2026-09-15T00:00:00Z")
        fun request() = IntegrationInstall.request(UUID.randomUUID(), integration, org, "stuvcommerce", "u", activated)

        val requested = request()
        installs.insert(requested)
        assertConflict { installs.insert(request()) }

        val active = installs.update(
            requested.copy(status = InstallStatus.ACTIVE, activatedAt = activated, updatedAt = activated), 0,
        )!!
        events.append(UUID.randomUUID(), active.id, InstallEventType.ACTIVATED, activated)
        val seen = events.listForApp("stuvcommerce", null, null, 10)
        assertEquals(1, seen.count { it.installId == active.id && it.type == InstallEventType.ACTIVATED })
        assertTrue(events.listForApp("stuvgraph", null, null, 10).none { it.installId == active.id }) // an app cannot see another app's events

        suspend fun recurringCharges(from: String, to: String): List<Long> {
            val start = Instant.parse(from)
            val end = Instant.parse(to)
            return IntegrationBilling.recurring(charges.activeDuring(org, "stuvcommerce", start, end), start, end)
                .map { it.amountMinor }
        }
        assertEquals(listOf(900L), recurringCharges("2026-10-01T00:00:00Z", "2026-11-01T00:00:00Z"))
        assertTrue(recurringCharges("2026-09-01T00:00:00Z", "2026-10-01T00:00:00Z").isEmpty())
    }
}