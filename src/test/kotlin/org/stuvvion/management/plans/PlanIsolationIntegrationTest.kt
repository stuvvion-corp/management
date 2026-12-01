package org.stuvvion.management.plans

import io.r2dbc.spi.ConnectionFactories
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.stuvvion.management.plans.adapter.output.persistence.R2dbcPlanRepository
import org.stuvvion.management.plans.domain.model.BillingPeriod
import org.stuvvion.management.plans.domain.model.ChargeType
import org.stuvvion.management.plans.domain.model.Plan
import org.stuvvion.management.plans.domain.model.PlanKey
import org.stuvvion.management.plans.domain.model.PlanVersion
import org.stuvvion.management.plans.domain.model.PlanVisibility
import org.stuvvion.management.plans.domain.model.Price
import org.testcontainers.postgresql.PostgreSQLContainer

@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PlanIsolationIntegrationTest {
    private val pg = PostgreSQLContainer("postgres:17-alpine")
    private lateinit var db: DatabaseClient
    private lateinit var repo: R2dbcPlanRepository

    @BeforeAll
    fun start() {
        pg.start()
        Flyway.configure().dataSource(pg.jdbcUrl, pg.username, pg.password).load().migrate()
        db = DatabaseClient.create(
            ConnectionFactories.get("r2dbc:postgresql://${pg.username}:${pg.password}@${pg.host}:${pg.firstMappedPort}/${pg.databaseName}"),
        )
        repo = R2dbcPlanRepository(db)
    }

    @AfterAll
    fun stop() = pg.stop()

    private suspend fun org(slug: String): UUID {
        val id = UUID.randomUUID()
        db.sql("INSERT INTO organizations.organization (id, slug, name, status, created_at, updated_at, version) VALUES (:id, :s, :n, 'ACTIVE', now(), now(), 0)")
            .bind("id", id).bind("s", slug).bind("n", slug).fetch().awaitRowsUpdated()
        return id
    }

    @Test
    fun `el plan privado de A no es visible para B`() = runTest {
        val now = Instant.now()
        val orgA = org("org-a")
        val orgB = org("org-b")
        db.sql("INSERT INTO catalog.application (id, app_key, name, kind) VALUES (:id, 'cms', 'CMS', 'CMS')")
            .bind("id", UUID.randomUUID()).fetch().awaitRowsUpdated()

        val plan = repo.insertPlan(Plan.create(UUID.randomUUID(), "cms", PlanKey.of("acme-ent"), "Acme", PlanVisibility.PRIVATE, orgA, "alice", now))
        val price = Price("USD", 999, ChargeType.RECURRING, BillingPeriod.MONTH)
        val draft = repo.insertVersion(PlanVersion.draft(UUID.randomUUID(), plan.id, 1, price, emptyList(), "alice", now))
        repo.markPublished(draft.published("bob", true, now), draft.version)

        assertNotNull(repo.findVisible(orgA, plan.id))
        assertNull(repo.findVisible(orgB, plan.id))
        assertNull(repo.findAssignable(draft.id, orgB))
        assertEquals(0, repo.listVisible(orgB, "cms", null, 50).size)
        assertEquals(1, repo.listVisible(orgA, "cms", null, 50).size)
    }
}
