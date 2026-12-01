package org.stuvvion.management

import io.r2dbc.spi.ConnectionFactories
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
import org.stuvvion.management.adminauth.adapter.output.persistence.R2dbcAdminUserRepository
import org.stuvvion.management.adminauth.domain.model.AdminUser
import org.stuvvion.management.serviceauth.adapter.output.persistence.R2dbcServiceAccountRepository
import org.stuvvion.management.serviceauth.domain.model.ServiceAccount
import org.testcontainers.postgresql.PostgreSQLContainer // [VERIFICAR] Testcontainers 2.x

/** M-02: concurrent failed attempts must all be counted; a read-modify-write would lose increments. */
@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FailedLoginAtomicityIntegrationTest {
    private val pg = PostgreSQLContainer("postgres:17-alpine")
    private lateinit var admins: R2dbcAdminUserRepository
    private lateinit var services: R2dbcServiceAccountRepository

    @BeforeAll
    fun start() {
        pg.start()
        Flyway.configure().dataSource(pg.jdbcUrl, pg.username, pg.password).load().migrate()
        val db = DatabaseClient.create(
            ConnectionFactories.get("r2dbc:postgresql://${pg.username}:${pg.password}@${pg.host}:${pg.firstMappedPort}/${pg.databaseName}"),
        )
        admins = R2dbcAdminUserRepository(db)
        services = R2dbcServiceAccountRepository(db)
    }

    @AfterAll fun stop() = pg.stop()

    @Test fun `admin failed attempts are counted atomically under concurrency`() = runTest {
        val now = Instant.parse("2026-11-26T10:00:00Z")
        val id = UUID.randomUUID()
        admins.insert(AdminUser(id, "atomic@example.com", "Atomic", "hash", true, setOf("platform-admin"), null, null, null, 0, null, null, null, now, now))
        coroutineScope { (1..9).map { async { admins.registerFailedLogin(id, 10, now.plusSeconds(900), now) } }.awaitAll() }
        assertEquals(9, admins.findById(id)!!.failedAttempts)
        admins.registerFailedLogin(id, 10, now.plusSeconds(900), now) // the 10th attempt locks and resets the counter
        val locked = admins.findById(id)!!
        assertEquals(0, locked.failedAttempts)
        assertNotNull(locked.lockedUntil)
        admins.registerSuccessfulLogin(id, now.plusSeconds(1000))
        assertNull(admins.findById(id)!!.lockedUntil)
    }

    @Test fun `service account failures are counted atomically`() = runTest {
        val now = Instant.parse("2026-11-26T10:00:00Z")
        services.insert(ServiceAccount(UUID.randomUUID(), "atomic-svc", "t", "h", null, null, setOf("usage:write"), null, true, 0, null, null, null, now, now))
        coroutineScope { (1..7).map { async { services.registerFailure("atomic-svc", 10, now.plusSeconds(900), now) } }.awaitAll() }
        assertEquals(7, services.findByClientId("atomic-svc")!!.failedAttempts)
    }
}
