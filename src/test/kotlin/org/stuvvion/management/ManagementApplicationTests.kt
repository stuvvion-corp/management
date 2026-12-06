package org.stuvvion.management

import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.postgresql.PostgreSQLContainer

/**
 * Boots the full Spring context against a real PostgreSQL (Flyway V1..V25 included).
 *
 * It is tagged "integration" on purpose: an untagged @SpringBootTest runs in `./gradlew test`, where no database exists,
 * and fails at Flyway ("Unable to obtain connection from database"). That failed the whole unit gate and the CI/release workflows.
 * Run with `./gradlew integrationTest` (Docker required).
 */
@Tag("integration")
@SpringBootTest
class ManagementApplicationTests {

    companion object {
        private val pg = PostgreSQLContainer("postgres:17-alpine").apply { start() }

        @JvmStatic
        @DynamicPropertySource
        fun database(registry: DynamicPropertyRegistry) {
            registry.add("spring.r2dbc.url") { "r2dbc:postgresql://${pg.host}:${pg.firstMappedPort}/${pg.databaseName}" }
            registry.add("spring.r2dbc.username") { pg.username }
            registry.add("spring.r2dbc.password") { pg.password }
            registry.add("spring.flyway.url") { pg.jdbcUrl }
            registry.add("spring.flyway.user") { pg.username }
            registry.add("spring.flyway.password") { pg.password }
        }
    }

    @Test
    fun contextLoads() {
    }
}
