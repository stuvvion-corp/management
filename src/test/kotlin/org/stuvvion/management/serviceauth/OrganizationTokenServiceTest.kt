package org.stuvvion.management.serviceauth

import java.time.Clock
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest
import org.springframework.http.HttpStatus
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.server.ResponseStatusException
import org.stuvvion.management.adminauth.adapter.output.security.JwtKeys
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.organizations.api.OrganizationLookup
import org.stuvvion.management.serviceauth.adapter.input.web.controller.OrganizationTokenController
import org.stuvvion.management.serviceauth.adapter.input.web.dto.request.OrganizationTokenRequest
import org.stuvvion.management.serviceauth.adapter.output.security.NimbusOrganizationTokens
import org.stuvvion.management.serviceauth.adapter.output.security.ServiceJwtDecoder
import org.stuvvion.management.serviceauth.application.service.OrganizationTokenService

class OrganizationTokenServiceTest {
    private val organization = UUID.randomUUID()
    private val keys = JwtKeys.ephemeral()
    private val records = mutableListOf<AuditRecord>()
    private val organizations = object : OrganizationLookup {
        override suspend fun exists(id: UUID) = id == organization
        override suspend fun isActive(id: UUID) = id == organization
    }
    private val audit = object : AuditRecorder { override suspend fun record(record: AuditRecord) { records += record } }
    private val service = OrganizationTokenService(NimbusOrganizationTokens(keys, "iss", "aud", "management", Clock.systemUTC()), organizations, audit)

    @Test fun `the token names the app and the organization and grants nothing else`() = runTest {
        val token = assertNotNull(service.issue("stuvvion-stuvpayments", organization, null))
        val jwt = ServiceJwtDecoder(keys.publicKey, "iss", "aud").decode(token.accessToken).block()!!
        assertEquals("stuvvion-stuvpayments", jwt.subject)
        assertEquals(organization.toString(), jwt.getClaimAsString("org_id"))
        assertNull(jwt.getClaimAsString("scope"))
        assertNull(jwt.getClaimAsString("role"))
        assertEquals(120, token.expiresInSeconds)
        assertEquals(AuditOutcome.SUCCESS to organization, records.single().let { it.outcome to it.organizationId })
    }

    @Test fun `an unknown or inactive organization is refused and audited`() = runTest {
        assertNull(service.issue("stuvvion-stuvpayments", UUID.randomUUID(), null))
        assertEquals(AuditOutcome.DENIED, records.single().outcome)
    }

    @Test fun `only a service account can ask, never a person or an organization token`() = runTest {
        val controller = OrganizationTokenController(service)
        fun jwt(vararg claims: Pair<String, String>) = Jwt.withTokenValue("t").header("alg", "RS256").subject("s").apply { claims.forEach { (k, v) -> claim(k, v) } }.build()
        for (refused in listOf(jwt(), jwt("actor_type" to "TENANT_USER", "org_id" to "$organization"), jwt("actor_type" to "SERVICE", "org_id" to "$organization"))) {
            assertEquals(HttpStatus.FORBIDDEN, assertFailsWith<ResponseStatusException> { controller.issue(refused, OrganizationTokenRequest(organization), null) }.statusCode)
        }
        assertEquals("no-store", controller.issue(jwt("actor_type" to "SERVICE"), OrganizationTokenRequest(organization), null).headers.cacheControl)
    }
}
