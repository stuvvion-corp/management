package org.stuvvion.management.usage

import io.r2dbc.spi.ConnectionFactories
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.stuvvion.management.billing.adapter.output.persistence.R2dbcBillingRepository
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.usage.adapter.output.persistence.R2dbcUsageStore
import org.stuvvion.management.usage.domain.model.UsageEvent
import org.stuvvion.management.usage.domain.model.UsageKind
import org.testcontainers.postgresql.PostgreSQLContainer

@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class UsageBillingIntegrationTest {
    private val pg = PostgreSQLContainer("postgres:17-alpine")
    private lateinit var db: DatabaseClient
    private val at = Instant.parse("2026-11-10T00:00:00Z")
    private val org = UUID.randomUUID()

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

    private suspend fun scalar(sql: String): Long =
        db.sql(sql).map { r, _ -> r.get(0, Long::class.javaObjectType) ?: 0L }.awaitOneOrNull()!!

    @Test
    fun `100 concurrent retries of the same event leave one row and count once`() = runBlocking {
        val store = R2dbcUsageStore(db)
        val e = UsageEvent("evt-1", org, "cms", "api.requests", UsageKind.USAGE, BigDecimal("7"), "request", at, "2026-11", null, null, 1)
        val inserted = (1..100).map {
            async { if (store.insertEvent(e, "svc", at)) { store.addToAggregate(org, "cms", "2026-11", "api.requests", e.quantity, at); 1 } else 0 }
        }.awaitAll().sum()
        assertEquals(1, inserted)
        assertEquals(1L, scalar("SELECT count(*) FROM metering.usage_event WHERE event_id = 'evt-1'"))
        assertEquals(7L, scalar("SELECT quantity::bigint FROM metering.usage_aggregate WHERE period = '2026-11'"))
        assertEquals(0, store.reconcile("2026-11").size)
    }

    @Test
    fun `inserting the invoice for the same period twice keeps only one`() = runBlocking {
        val repo = R2dbcBillingRepository(db)
        fun inv() = Invoice(UUID.randomUUID(), org, "cms", "2026-10", UUID.randomUUID(), UUID.randomUUID(), InvoiceStatus.DRAFT,
            "USD", 0, null, "admin", at, at, 0, emptyList())
        assertEquals(true, repo.insertIfAbsent(inv()))
        assertEquals(false, repo.insertIfAbsent(inv()))
        assertEquals(1L, scalar("SELECT count(*) FROM billing.invoice WHERE period = '2026-10'"))
    }
}
