package org.stuvvion.management.payments

import io.r2dbc.spi.ConnectionFactories
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.test.assertFails
import kotlinx.coroutines.test.runTest
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.stuvvion.management.payments.adapter.output.persistence.R2dbcPaymentRepository
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.PaymentStatus
import org.stuvvion.management.payments.domain.model.WebhookOutcome
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.testcontainers.postgresql.PostgreSQLContainer // [VERIFICAR] Testcontainers 2.x; en 1.x: org.testcontainers.containers.PostgreSQLContainer

/** Requiere Docker. `./gradlew integrationTest`. Comprueba índices parciales (un cobro abierto/exitoso por referencia), CHECK y control de versión. */
@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PaymentsPostgresIntegrationTest {
    private val pg = PostgreSQLContainer("postgres:17-alpine")
    private lateinit var db: DatabaseClient
    private lateinit var repo: R2dbcPaymentRepository
    private val now: Instant = Instant.parse("2026-11-16T10:00:00Z").truncatedTo(ChronoUnit.MICROS)

    @BeforeAll fun start() {
        pg.start()
        Flyway.configure().dataSource(pg.jdbcUrl, pg.username, pg.password).load().migrate()
        db = DatabaseClient.create(ConnectionFactories.get("r2dbc:postgresql://${pg.username}:${pg.password}@${pg.host}:${pg.firstMappedPort}/${pg.databaseName}"))
        repo = R2dbcPaymentRepository(db)
    }

    @AfterAll fun stop() = pg.stop()

    private fun open(ref: UUID = UUID.randomUUID(), purpose: PaymentPurpose = PaymentPurpose.INVOICE, amount: Long = 1500) =
        Payment.open(UUID.randomUUID(), PaymentProvider.STRIPE, purpose, ref, UUID.randomUUID(), amount, "USD", "Invoice", now)

    @Test fun `insert, find and the session update round trip`() = runTest {
        val p = repo.insert(open())
        assertEquals(p.id, repo.findById(p.id)?.id); assertEquals(p.id, repo.findOpen(p.purpose, p.referenceId)?.id)
        val updated = repo.update(p.withSession("cs_1", "https://pay/x", now), 0)!!
        assertEquals(1L, updated.version); assertEquals("cs_1", repo.findById(p.id)!!.providerSessionId)
        assertNull(repo.update(p.withSession("cs_2", "https://pay/y", now), 0)) // versión vieja
    }

    @Test fun `only one open payment per reference`() = runTest {
        val first = repo.insert(open())
        try { repo.insert(open(ref = first.referenceId)); throw AssertionError("expected conflict") } catch (_: ConflictException) { }
        val cancelled = repo.update(first.cancel(now), 0)!!
        assertEquals(PaymentStatus.CANCELLED, cancelled.status)
        assertNotNull(repo.insert(open(ref = first.referenceId))) // liberada la referencia, se puede reabrir
    }

    @Test fun `only one successful payment per reference`() = runTest {
        val ref = UUID.randomUUID()
        val a = repo.insert(open(ref)); repo.update(a.settle(WebhookOutcome.SUCCEEDED, "pi_1", now), 0)
        val b = repo.insert(open(ref))
        assertFails { repo.update(b.settle(WebhookOutcome.SUCCEEDED, "pi_2", now), 0) } // índice único parcial: no hay doble pago
    }

    @Test fun `unnotified settled payments are listed until marked notified`() = runTest {
        val p = repo.insert(open()); val s = repo.update(p.settle(WebhookOutcome.SUCCEEDED, "pi_9", now), 0)!!
        assertTrue(repo.listUnnotified(now.plusSeconds(60), 50).any { it.id == s.id })
        assertTrue(repo.markNotified(s.id, now)); assertTrue(!repo.markNotified(s.id, now))
        assertTrue(repo.listUnnotified(now.plusSeconds(60), 50).none { it.id == s.id })
    }

    @Test fun `check constraints reject invalid rows`() = runTest {
        val p = repo.insert(open())
        assertFails {
            db.sql("UPDATE payments.payment SET amount_minor = 0 WHERE id = :id").bind("id", p.id).fetch().awaitRowsUpdated()
        }
    }

    @Test fun `a card attempt is stored, claimed once and cleared`() = runTest {
        val hold = java.time.Duration.ofHours(48)
        val p = repo.insert(open())
        val claimed = repo.update(p.beginCardAttempt(now, hold), 0)!!
        assertEquals(now, repo.findById(p.id)!!.cardAttemptAt)
        assertNull(repo.update(p.beginCardAttempt(now, hold), 0)) // dos envíos simultáneos: solo uno reserva
        val review = repo.update(claimed.withCardAttemptReference("RB-4", now), 1)!!
        assertEquals("RB-4", repo.findById(p.id)!!.cardAttemptReference)
        repo.update(review.endCardAttempt(now), 2)!!
        assertNull(repo.findById(p.id)!!.cardAttemptAt); assertNull(repo.findById(p.id)!!.cardAttemptReference)
    }
}
