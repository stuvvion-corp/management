package org.stuvvion.management.observability

import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.ApplicationContext
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt
import org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.springSecurity
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.reactive.server.WebTestClient
import org.stuvvion.management.observability.application.service.RequestLogBuffer
import org.testcontainers.postgresql.PostgreSQLContainer

/** Peticiones reales con la seguridad real: qué se registra, qué no y quién lo ve. */
@Tag("integration")
@SpringBootTest
class ObservabilityIntegrationTest {
    companion object {
        private val pg = PostgreSQLContainer("postgres:17-alpine").apply { start() }

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.r2dbc.url") { "r2dbc:postgresql://${pg.host}:${pg.firstMappedPort}/${pg.databaseName}" }
            registry.add("spring.r2dbc.username") { pg.username }
            registry.add("spring.r2dbc.password") { pg.password }
            registry.add("spring.flyway.url") { pg.jdbcUrl }
            registry.add("spring.flyway.user") { pg.username }
            registry.add("spring.flyway.password") { pg.password }
        }
    }

    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var buffer: RequestLogBuffer
    @Autowired private lateinit var db: DatabaseClient
    private val client by lazy { WebTestClient.bindToApplicationContext(context).apply(springSecurity()).build() }
    private val base = "/api/v1/platform/observability"

    private fun signedIn(actor: String, vararg scopes: String, claims: Map<String, String> = emptyMap()) = client.mutateWith(
        mockJwt().jwt { j -> j.subject("someone").claim("actor_type", actor); claims.forEach { (k, v) -> j.claim(k, v) } }.authorities(scopes.map { SimpleGrantedAuthority("SCOPE_$it") }),
    )
    private fun operator() = signedIn("PLATFORM_USER", "platform:operate")

    @Test
    fun `requests are recorded by caller and only platform operators read them`() {
        val org = UUID.randomUUID()
        client.get().uri("/api/v1/organizations").exchange().expectStatus().isUnauthorized
        client.post().uri("/api/v1/tenant/auth/login").header("Content-Type", "application/json").bodyValue("{").exchange().expectStatus().is4xxClientError
        signedIn("PLATFORM_USER", "organizations:read").get().uri("/api/v1/organizations/$org").exchange().expectStatus().isNotFound.expectHeader().exists("X-Request-Id")
        signedIn("SERVICE", "entitlements:read", claims = mapOf("org_id" to org.toString(), "app_key" to "stuvcommerce"))
            .get().uri("/api/v1/organizations/$org/entitlements").exchange()
        signedIn("PLATFORM_USER", "applications:read").get().uri("/api/v1/applications").exchange().expectStatus().isOk
        runBlocking { buffer.flush() }

        // Ni el 401 ni el inicio de sesión fallido: sin identificarse no se puede llenar el registro.
        operator().get().uri("$base/requests?period=24h").exchange().expectStatus().isOk.expectBody()
            .jsonPath("$.items.length()").isEqualTo(3).jsonPath("$.nextBefore").isEmpty
            .jsonPath("$.items[0].route").isEqualTo("/api/v1/applications").jsonPath("$.items[0].caller").isEqualTo("ADMIN").jsonPath("$.items[0].client").isEmpty
            .jsonPath("$.items[1].caller").isEqualTo("SERVICE").jsonPath("$.items[1].client").isEqualTo("stuvcommerce").jsonPath("$.items[1].organizationId").isEqualTo(org.toString())
            .jsonPath("$.items[2].route").isEqualTo("/api/v1/organizations/{id}").jsonPath("$.items[2].status").isEqualTo(404)
        operator().get().uri("$base/requests?limit=1").exchange().expectBody().jsonPath("$.items.length()").isEqualTo(1).jsonPath("$.nextBefore").isNotEmpty
        operator().get().uri("$base/requests?status=5xx").exchange().expectBody().jsonPath("$.items.length()").isEqualTo(0)
        operator().get().uri("$base/overview?period=24h").exchange().expectStatus().isOk.expectBody()
            .jsonPath("$.api.requests").isEqualTo(3).jsonPath("$.api.series.length()").isEqualTo(25).jsonPath("$.api.callers.length()").isEqualTo(2)

        signedIn("PLATFORM_USER", "billing:read").get().uri("$base/overview").exchange().expectStatus().isForbidden
        signedIn("TENANT_USER", "tenant:profile").get().uri("$base/requests").exchange().expectStatus().isForbidden
        operator().get().uri("$base/overview?period=1y").exchange().expectStatus().isEqualTo(422)
    }

    @Test
    fun `unfinished payments and invoices show up as pending work`() {
        suspend fun sql(text: String) { db.sql(text).fetch().awaitRowsUpdated() }
        fun payment(status: String, age: String, extra: String) =
            "INSERT INTO payments.payment (id, provider, purpose, reference_id, organization_id, amount_minor, currency, description, status, created_at, updated_at, settled_at, notified_at, payer_email, receipt_sent_at) " +
                "VALUES (gen_random_uuid(), 'NUVEI', 'INVOICE', gen_random_uuid(), gen_random_uuid(), 100, 'USD', 'd', '$status', now() - interval '$age', now(), $extra)"
        runBlocking {
            sql(payment("SUCCEEDED", "2 hours", "now() - interval '2 hours', NULL, 'a@example.com', NULL"))          // ni aplicado ni con recibo
            sql(payment("SUCCEEDED", "5 minutes", "now(), NULL, 'a@example.com', NULL"))                           // aún en su plazo normal
            sql(payment("CANCELLED", "3 hours", "now() - interval '3 hours', now(), NULL, NULL"))
            sql(payment("PENDING", "30 hours", "NULL, NULL, NULL, NULL"))
        }
        val body = operator().get().uri("$base/overview?period=24h").exchange().expectStatus().isOk.expectBody()
        body.jsonPath("$.attention.paymentsNotApplied").isEqualTo(1).jsonPath("$.attention.receiptsNotSent").isEqualTo(1).jsonPath("$.attention.taxDocumentsRejected").isEqualTo(0)
            .jsonPath("$.payments.succeeded").isEqualTo(2).jsonPath("$.payments.notCompleted").isEqualTo(1).jsonPath("$.previousPayments.pending").isEqualTo(1)
    }

    @Test
    fun `old entries are pruned`() = runBlocking {
        val insert = "INSERT INTO observability.request_log (request_id, caller, method, route, status, duration_ms, created_at) VALUES (gen_random_uuid(), 'SERVICE', 'GET', '/old', 200, 1, now() - interval '90 days')"
        db.sql(insert).fetch().awaitRowsUpdated()
        buffer.prune(java.time.Instant.now().minus(java.time.Duration.ofDays(60)))
        assertEquals(0L, db.sql("DELETE FROM observability.request_log WHERE route = '/old'").fetch().awaitRowsUpdated())
    }
}
