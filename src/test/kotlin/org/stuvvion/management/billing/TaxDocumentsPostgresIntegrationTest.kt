package org.stuvvion.management.billing

import io.r2dbc.spi.ConnectionFactories
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.r2dbc.core.DatabaseClient
import org.stuvvion.management.metrics.adapter.output.persistence.R2dbcMetricsReader
import org.stuvvion.management.billing.adapter.output.persistence.R2dbcBillingProfileRepository
import org.stuvvion.management.billing.adapter.output.persistence.R2dbcBillingRepository
import org.stuvvion.management.billing.adapter.output.persistence.R2dbcTaxDocumentRepository
import org.stuvvion.management.billing.domain.model.BillingProfile
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.billing.domain.model.TaxBuyer
import org.stuvvion.management.billing.domain.model.TaxDocument
import org.stuvvion.management.billing.domain.model.TaxDocumentStatus
import org.stuvvion.management.billing.domain.model.TaxIdType
import org.testcontainers.postgresql.PostgreSQLContainer

@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TaxDocumentsPostgresIntegrationTest {
    private val pg = PostgreSQLContainer("postgres:17-alpine")
    private lateinit var db: DatabaseClient
    private val now: Instant = Instant.parse("2026-12-05T10:00:00Z")
    private val buyer = TaxBuyer.of(TaxIdType.RUC, "1790016919001", "Empresa S.A.", "Quito", "pagos@empresa.ec")

    @BeforeAll fun start() {
        pg.start()
        Flyway.configure().dataSource(pg.jdbcUrl, pg.username, pg.password).load().migrate()
        db = DatabaseClient.create(ConnectionFactories.get("r2dbc:postgresql://${pg.username}:${pg.password}@${pg.host}:${pg.firstMappedPort}/${pg.databaseName}"))
    }

    @AfterAll fun stop() = pg.stop()

    @Test
    fun `platform reports run against the real schema`() = runTest {
        val org = UUID.randomUUID()
        db.sql("INSERT INTO organizations.organization (id, slug, name, created_at, updated_at) VALUES (:id, 'reportes', 'Reportes', now(), now())")
            .bind("id", org).fetch().rowsUpdated().block()
        val reader = R2dbcMetricsReader(db)
        val row = reader.clientBilling("2026-12").single { it.client.organizationId == org }
        assertEquals("Reportes", row.client.name); assertNull(row.invoiceId); assertNull(row.totalMinor)
        assertTrue(reader.clientUsage("2026-12").isEmpty())
        assertTrue(reader.paymentContexts(listOf(UUID.randomUUID())).isEmpty())
    }

    @Test
    fun `the billing profile is created and replaced`() = runTest {
        val repo = R2dbcBillingProfileRepository(db)
        val org = UUID.randomUUID()
        assertNull(repo.find(org))
        repo.save(BillingProfile(org, buyer, "u1", now)); repo.save(BillingProfile(org, buyer.copy(legalName = "Nueva S.A."), "u2", now))
        assertEquals("Nueva S.A.", repo.find(org)!!.buyer.legalName); assertEquals("u2", repo.find(org)!!.updatedBy)
    }

    @Test
    fun `a tax document round trips, is listed when due and rejects stale updates`() = runTest {
        val org = UUID.randomUUID()
        val invoice = Invoice(UUID.randomUUID(), org, "cms", "2026-12", UUID.randomUUID(), UUID.randomUUID(), InvoiceStatus.PAID, "USD", 11500, null, "x", now, now, 0, emptyList())
        R2dbcBillingRepository(db).insertIfAbsent(invoice)
        val repo = R2dbcTaxDocumentRepository(db)
        val pending = TaxDocument.pending(invoice, "19", now)
        assertTrue(repo.insertIfAbsent(pending)); assertFalse(repo.insertIfAbsent(pending))
        assertEquals(pending, repo.find(invoice.id))
        assertEquals(listOf(pending), repo.listDue(now, 10)); assertTrue(repo.listDue(now.minusSeconds(1), 10).isEmpty())
        val authorized = pending.prepared(buyer, LocalDate.parse("2026-12-05"), now)
            .copy(status = TaxDocumentStatus.AUTHORIZED, externalId = UUID.randomUUID(), accessKey = "K", authorizationNumber = "A", authorizedAt = now)
        val saved = repo.update(authorized)!!
        assertEquals(saved, repo.find(invoice.id)); assertNull(repo.update(authorized))
        assertEquals(listOf(saved), repo.listByOrganization(org, 10))
        assertEquals(listOf(saved), repo.listByStatus(TaxDocumentStatus.AUTHORIZED, 10)); assertTrue(repo.listByStatus(TaxDocumentStatus.SENT, 10).isEmpty())
        assertEquals(1, repo.listByStatus(null, 10).size); assertTrue(repo.listDue(now, 10).isEmpty())
    }
}
