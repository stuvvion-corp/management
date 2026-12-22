package org.stuvvion.management.billing

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.stuvvion.management.organizations.adapter.output.persistence.R2dbcOrganizationRepository
import org.stuvvion.management.organizations.domain.model.Organization
import org.stuvvion.management.organizations.domain.model.Slug
import org.stuvvion.management.tenantauth.application.port.output.TenantAccessTokenIssuer
import org.stuvvion.management.tenantauth.application.port.output.TenantSessionRepository
import org.stuvvion.management.tenantauth.application.port.output.TenantUserRepository
import org.stuvvion.management.tenantauth.domain.model.TenantRole
import org.stuvvion.management.tenantauth.domain.model.TenantSession
import org.stuvvion.management.tenantauth.domain.model.TenantUser
import org.stuvvion.management.tenantauth.domain.service.TenantScopes
import org.testcontainers.postgresql.PostgreSQLContainer

/** Arranca Management con la factura electrónica encendida y comprueba rutas, permisos y aislamiento entre organizaciones. */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BillingProfileHttpIntegrationTest {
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
            registry.add("management.billing.einvoicing.enabled") { "true" }
            registry.add("management.billing.einvoicing.base-url") { "http://127.0.0.1:1" }
            registry.add("management.billing.einvoicing.issuer-organization-id") { UUID.randomUUID().toString() }
            registry.add("management.billing.einvoicing.emission-point-id") { UUID.randomUUID().toString() }
        }
    }

    @Value("\${local.server.port}") private var port: Int = 0
    @Autowired private lateinit var tokens: TenantAccessTokenIssuer
    @Autowired private lateinit var users: TenantUserRepository
    @Autowired private lateinit var sessions: TenantSessionRepository
    @Autowired private lateinit var db: DatabaseClient
    private val organizations by lazy { R2dbcOrganizationRepository(db) }
    private val http = HttpClient.newHttpClient()
    private val org = UUID.randomUUID()
    private val profile = """{"idType":"CEDULA","idNumber":"1710034065","legalName":"Ana Pérez","address":"Quito","email":"ana@example.com"}"""

    /** Cuenta y sesión reales: el decodificador comprueba en la base que la sesión siga viva. */
    private fun token(role: TenantRole, organization: UUID = org): String = runBlocking {
        val now = Instant.now()
        if (organizations.findById(organization) == null) organizations.insert(Organization.create(organization, Slug.of("org-" + organization.toString().take(8)), "Org", now))
        val user = TenantUser(UUID.randomUUID(), organization, "${UUID.randomUUID()}@example.com", "A", null, role, true, now, now, 0, null, null, null, now, now)
        val session = UUID.randomUUID()
        users.insert(user)
        sessions.insert(TenantSession(session, user.id, session.toString(), null, null, null, now, now, now.plusSeconds(600), null))
        tokens.issue(user, session, TenantScopes.forUser(role, true))
    }

    private fun call(method: String, path: String, token: String?, body: String? = null): HttpResponse<String> {
        val b = HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path")).header("Content-Type", "application/json")
            .method(method, body?.let { HttpRequest.BodyPublishers.ofString(it) } ?: HttpRequest.BodyPublishers.noBody())
        token?.let { b.header("Authorization", "Bearer $it") }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString())
    }

    @Test
    fun `the owner saves the billing data, members only read them and other organizations see nothing`() {
        val path = "/api/v1/organizations/$org/billing-profile"
        val owner = token(TenantRole.OWNER)
        assertEquals(401, call("GET", path, null).statusCode())
        call("GET", path, owner).let { assertEquals(200, it.statusCode()); assertTrue("\"required\":true" in it.body(), it.body()) }
        assertEquals(403, call("PUT", path, token(TenantRole.MEMBER), profile).statusCode())
        assertEquals(200, call("PUT", path, owner, profile).statusCode())
        call("PUT", path, owner, profile.replace("1710034065", "1710034066")).let { assertEquals(422, it.statusCode()); assertTrue("tax_id_invalid" in it.body()) }
        assertTrue("1710034065" in call("GET", path, token(TenantRole.MEMBER)).body())
        val stranger = token(TenantRole.OWNER, UUID.randomUUID())
        assertEquals(404, call("GET", path, stranger).statusCode())
        assertEquals(404, call("PUT", path, stranger, profile).statusCode())
        call("GET", "/api/v1/organizations/$org/tax-documents", owner).let { assertEquals(200, it.statusCode()); assertEquals("[]", it.body()) }
        assertEquals(404, call("GET", "/api/v1/organizations/$org/tax-documents/${UUID.randomUUID()}/pdf", owner).statusCode())
        assertEquals(403, call("GET", "/api/v1/platform/billing/tax-documents", owner).statusCode())
    }
}
