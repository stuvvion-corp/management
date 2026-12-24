package org.stuvvion.management

import io.r2dbc.spi.ConnectionFactories
import java.time.Instant
import java.util.UUID
import kotlin.test.assertContentEquals
import kotlin.test.assertFails
import kotlinx.coroutines.test.runTest
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOne
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.stuvvion.management.organizations.adapter.output.persistence.R2dbcOrganizationRepository
import org.stuvvion.management.organizations.application.query.ListOrganizationsQuery
import org.stuvvion.management.organizations.application.query.OrganizationCursor
import org.stuvvion.management.organizations.domain.model.Organization
import org.stuvvion.management.organizations.domain.model.OrganizationStatus
import org.stuvvion.management.organizations.domain.model.Slug
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.testcontainers.postgresql.PostgreSQLContainer // [VERIFICAR] Testcontainers 2.x; en 1.x: org.testcontainers.containers.PostgreSQLContainer

@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PostgresIntegrationTest {

    private val pg = PostgreSQLContainer("postgres:17-alpine")
    private lateinit var db: DatabaseClient
    private lateinit var repo: R2dbcOrganizationRepository

    @BeforeAll
    fun start() {
        pg.start()
        Flyway.configure().dataSource(pg.jdbcUrl, pg.username, pg.password).load().migrate()
        val cf = ConnectionFactories.get(
            "r2dbc:postgresql://${pg.username}:${pg.password}@${pg.host}:${pg.firstMappedPort}/${pg.databaseName}",
        )
        db = DatabaseClient.create(cf)
        repo = R2dbcOrganizationRepository(db)
    }

    @AfterAll
    fun stop() = pg.stop()

    @BeforeEach
    fun clean() = runTest { db.sql(DELETE_ALL).fetch().awaitRowsUpdated() }

    private fun org(slug: String, name: String = "Org $slug", at: Instant = BASE) =
        Organization.create(UUID.randomUUID(), Slug.of(slug), name, at)

    @Test
    fun `A SQL injection payload is saved as text and the table continues to exist`() = runTest {
        val payload = "'; DROP TABLE organizations.organization; --"
        val saved = repo.insert(org("evil-corp", payload))

        assertEquals(payload, repo.findById(saved.id)?.name)
        val tables = db.sql(TABLE_EXISTS).map { row, _ -> row.get("c", Long::class.javaObjectType)!! }.awaitOne()
        assertEquals(1L, tables)
    }

    @Test
    fun `A malicious slug is rejected before reaching the database`() {
        assertThrows(InvalidInputException::class.java) { Slug.of("a'; DROP TABLE x; --") }
    }

    @Test
    fun `A duplicate slug translates to a ConflictException`() = runTest {
        repo.insert(org("acme"))
        val failure = runCatching { repo.insert(org("acme")) }.exceptionOrNull()
        assertTrue(failure is ConflictException, "expected ConflictException, got $failure")
    }

    @Test
    fun `keyset pagination visits every row without duplicates or gaps, even with tied created_at`() = runTest {

        val all = (0 until 4).map { repo.insert(org("org-distinct-$it", at = BASE.plusSeconds(it.toLong()))) } +
                (0 until 6).map { repo.insert(org("org-tied-$it", at = BASE.plusSeconds(100))) }

        val seen = mutableListOf<Organization>()
        var cursor: OrganizationCursor? = null
        do {
            val page = repo.list(ListOrganizationsQuery(status = null, cursor = cursor, limit = 3))
            seen += page
            cursor = page.lastOrNull()?.let { OrganizationCursor(it.createdAt, it.id) }
        } while (page.size == 3)

        assertEquals(all.size, seen.size)
        assertEquals(all.map { it.id }.toSet(), seen.map { it.id }.toSet())

        val expectedOrder = all.sortedWith(
            compareByDescending<Organization> { it.createdAt }.thenByDescending { it.id.toString() },
        )
        assertContentEquals(expectedOrder.map { it.id }, seen.map { it.id })
    }

    @Test
    fun `filtering by status combined with keyset`() = runTest {
        repo.insert(org("active-one", at = BASE))
        val suspended = repo.insert(org("susp-one", at = BASE.plusSeconds(1)))
        repo.updateStatus(suspended.id, OrganizationStatus.SUSPENDED, expectedVersion = 0, now = BASE.plusSeconds(2))

        val page = repo.list(ListOrganizationsQuery(OrganizationStatus.SUSPENDED, cursor = null, limit = 10))
        assertEquals(listOf(suspended.id), page.map { it.id })
    }

    @Test
    fun `solo un cobro que aun se puede devolver impide anular la factura a mano`() = runTest {
        val payments = org.stuvvion.management.payments.adapter.output.persistence.R2dbcPaymentRepository(db)
        val invoice = UUID.randomUUID()
        val payment = UUID.randomUUID()
        val invoiceType = org.stuvvion.management.payments.api.model.PaymentPurpose.INVOICE
        db.sql(
            """
            INSERT INTO payments.payment (id, provider, purpose, reference_id, organization_id, amount_minor, currency, description, status, created_at, updated_at, settled_at)
            VALUES (:id, 'NUVEI', 'INVOICE', :ref, :org, 1500, 'USD', 'test', 'SUCCEEDED', :at, :at, :at)
            """,
        ).bind("id", payment).bind("ref", invoice).bind("org", UUID.randomUUID()).bind("at", BASE).fetch().awaitRowsUpdated()

        assertTrue(payments.hasRefundable(invoiceType, invoice, BASE.minusSeconds(60)))
        assertFalse(payments.hasRefundable(invoiceType, invoice, BASE.plusSeconds(60))) // plazo vencido

        db.sql(
            """
            INSERT INTO payments.refund (id, payment_id, organization_id, amount_minor, currency, reason, status, request_key, requested_by, created_at, updated_at)
            VALUES (:id, :payment, :org, 1500, 'USD', 'test', 'PENDING', 'k1', 'admin', :at, :at)
            """,
        ).bind("id", UUID.randomUUID()).bind("payment", payment).bind("org", UUID.randomUUID()).bind("at", BASE).fetch().awaitRowsUpdated()
        assertTrue(payments.hasRefundable(invoiceType, invoice, BASE.plusSeconds(60))) // reembolso en curso

        db.sql("UPDATE payments.refund SET status = 'SUCCEEDED'").fetch().awaitRowsUpdated()
        assertFalse(payments.hasRefundable(invoiceType, invoice, BASE.minusSeconds(60))) // ya devuelto
    }

    @Test
    fun `una factura pagada se puede anular en la base, sin tocar importes ni revivirla`() = runTest {
        val id = UUID.randomUUID()
        db.sql(
            """
            INSERT INTO billing.invoice (id, organization_id, app_key, period, subscription_id, plan_version_id, status, currency, total_minor, created_by, created_at, updated_at)
            VALUES (:id, :org, 'stuvgraph', '2026-12', :sub, :plan, 'DRAFT', 'USD', 1500, 'test', :at, :at)
            """,
        ).bind("id", id).bind("org", UUID.randomUUID()).bind("sub", UUID.randomUUID()).bind("plan", UUID.randomUUID()).bind("at", BASE).fetch().awaitRowsUpdated()
        suspend fun set(change: String) = db.sql("UPDATE billing.invoice SET $change WHERE id = :id").bind("id", id).fetch().awaitRowsUpdated()

        set("status = 'ISSUED'")
        set("status = 'PAID'")
        assertFails { set("status = 'VOID', void_reason = 'x', total_minor = 1") }
        assertFails { set("status = 'ISSUED'") }
        assertEquals(1L, set("status = 'VOID', void_reason = 'x'"))
        assertFails { set("status = 'PAID'") }
    }

    @Test
    fun `audit_event is insert only`() = runTest {
        val id = UUID.randomUUID()
        db.sql(INSERT_AUDIT).bind("id", id).fetch().awaitRowsUpdated()

        assertFails { db.sql(UPDATE_AUDIT).bind("id", id).fetch().awaitRowsUpdated() }
        assertFails { db.sql(DELETE_AUDIT).bind("id", id).fetch().awaitRowsUpdated() }
    }

    private companion object {
        val BASE: Instant = Instant.parse("2026-01-01T00:00:00Z")
        const val DELETE_ALL = "DELETE FROM organizations.organization"
        const val TABLE_EXISTS =
            "SELECT count(*) AS c FROM information_schema.tables " +
                    "WHERE table_schema = 'organizations' AND table_name = 'organization'"
        const val INSERT_AUDIT =
            "INSERT INTO audit.audit_event (id, occurred_at, actor_id, actor_type, action, target_type, outcome) " +
                    "VALUES (:id, now(), 'test', 'SYSTEM', 'test.action', 'test', 'SUCCESS')"
        const val UPDATE_AUDIT = "UPDATE audit.audit_event SET action = 'tampered' WHERE id = :id"
        const val DELETE_AUDIT = "DELETE FROM audit.audit_event WHERE id = :id"
    }
}
