package org.stuvvion.management.serviceauth

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.springframework.security.oauth2.jwt.JwtException
import org.stuvvion.management.adminauth.adapter.output.security.JwtKeys
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.serviceauth.adapter.output.security.NimbusServiceTokenIssuer
import org.stuvvion.management.serviceauth.adapter.output.security.ServiceJwtDecoder
import org.stuvvion.management.serviceauth.application.port.output.ServiceAccountRepository
import org.stuvvion.management.serviceauth.application.service.ServiceAuthService
import org.stuvvion.management.serviceauth.domain.model.ServiceAccount

// Starts at the current time because the decoder validates expiry against the system clock.
private class MutableClock(var now: Instant = Instant.now()) : Clock() {
    override fun getZone(): ZoneId = ZoneId.of("UTC")
    override fun withZone(zone: ZoneId?): Clock = this
    override fun instant(): Instant = now
}

private class FakeAccounts : ServiceAccountRepository {
    val map = linkedMapOf<String, ServiceAccount>()

    override suspend fun findByClientId(clientId: String) = map[clientId]

    override suspend fun list(limit: Int) = map.values.toList()

    override suspend fun insert(account: ServiceAccount) {
        map[account.clientId] = account
    }

    override suspend fun update(clientId: String, description: String, scopes: Set<String>, appKey: String?, now: Instant): Boolean {
        val a = map[clientId] ?: return false
        map[clientId] = a.copy(description = description, scopes = scopes, appKey = appKey, updatedAt = now)
        return true
    }

    override suspend fun registerFailure(clientId: String, maxAttempts: Int, lockedUntil: Instant, now: Instant) {
        val a = map[clientId] ?: return
        val f = a.failedAttempts + 1
        map[clientId] = if (f >= maxAttempts) {
            a.copy(failedAttempts = 0, lockedUntil = lockedUntil)
        } else {
            a.copy(failedAttempts = f)
        }
    }

    override suspend fun registerSuccess(clientId: String, now: Instant) {
        map[clientId] = map.getValue(clientId).copy(failedAttempts = 0, lockedUntil = null, lastUsedAt = now)
    }

    override suspend fun rotateSecret(clientId: String, newHash: String, previousValidUntil: Instant?, now: Instant): Boolean {
        val a = map[clientId] ?: return false
        map[clientId] = a.copy(
            previousSecretHash = if (previousValidUntil == null) null else a.secretHash,
            previousValidUntil = previousValidUntil,
            secretHash = newHash,
            rotatedAt = now,
        )
        return true
    }

    override suspend fun setEnabled(clientId: String, enabled: Boolean, now: Instant): Boolean {
        val a = map[clientId] ?: return false
        map[clientId] = a.copy(enabled = enabled)
        return true
    }
}

private class RecordingAudit : AuditRecorder {
    val records = mutableListOf<AuditRecord>()
    override suspend fun record(record: AuditRecord) {
        records += record
    }
}

class ServiceAuthServiceTest {
    private val clock = MutableClock()
    private val keys = JwtKeys.ephemeral()
    private val issuer = NimbusServiceTokenIssuer(keys, "iss-service", "aud-test", 300, clock)
    private val repo = FakeAccounts()
    private val audit = RecordingAudit()
    private val service = ServiceAuthService(repo, issuer, audit, clock, maxFailedAttempts = 3, lockDuration = Duration.ofMinutes(15))

    private suspend fun createAccount(scopes: Set<String> = setOf("entitlements:read", "usage:write")) =
        service.create("admin-1", "stuvvion-test", "test", scopes, "stuvgraph")

    @Test fun `an account can be corrected without changing its secret`() = runTest {
        val created = createAccount()
        val updated = assertNotNull(service.update("admin-1", "stuvvion-test", "fixed", setOf("usage:write"), " "))
        assertEquals(setOf("usage:write"), updated.scopes)
        assertEquals(null, updated.appKey)
        assertNotNull(service.clientCredentials("stuvvion-test", created.clientSecret, null))
        assertEquals(null, service.update("admin-1", "missing", "x", setOf("usage:write"), null))
    }

    @Test fun `valid credentials produce a token whose claims are signed and scoped`() = runTest {
        val created = createAccount()
        val token = assertNotNull(service.clientCredentials("stuvvion-test", created.clientSecret, null))
        assertEquals(setOf("entitlements:read", "usage:write"), token.scopes)
        val jwt = ServiceJwtDecoder(keys.publicKey, "iss-service", "aud-test").decode(token.accessToken).block()!!
        assertEquals("stuvvion-test", jwt.subject)
        assertEquals("SERVICE", jwt.getClaimAsString("actor_type"))
        assertEquals("stuvgraph", jwt.getClaimAsString("app_key"))
        assertEquals("entitlements:read usage:write", jwt.getClaimAsString("scope"))
    }

    @Test fun `wrong secret and unknown client are indistinguishable`() = runTest {
        createAccount()
        assertNull(service.clientCredentials("stuvvion-test", "sas_wrong", null))
        assertNull(service.clientCredentials("does-not-exist", "sas_wrong", null))
    }

    @Test fun `account locks after repeated failures even with the right secret afterwards`() = runTest {
        val created = createAccount()
        repeat(3) { assertNull(service.clientCredentials("stuvvion-test", "bad", null)) }
        assertNull(service.clientCredentials("stuvvion-test", created.clientSecret, null))
        clock.now = clock.now.plus(Duration.ofMinutes(16))
        assertNotNull(service.clientCredentials("stuvvion-test", created.clientSecret, null))
    }

    @Test fun `requested scopes can narrow but never widen`() = runTest {
        val created = createAccount()
        val narrow = assertNotNull(service.clientCredentials("stuvvion-test", created.clientSecret, setOf("usage:write")))
        assertEquals(setOf("usage:write"), narrow.scopes)
        assertNull(service.clientCredentials("stuvvion-test", created.clientSecret, setOf("users:security")))
    }

    @Test fun `disabled account is refused`() = runTest {
        val created = createAccount()
        assertTrue(service.setEnabled("admin-1", "stuvvion-test", false))
        assertNull(service.clientCredentials("stuvvion-test", created.clientSecret, null))
    }

    @Test fun `rotation keeps the old secret valid only during the grace period`() = runTest {
        val first = createAccount()
        val second = assertNotNull(service.rotate("admin-1", "stuvvion-test", 600))
        assertNotNull(service.clientCredentials("stuvvion-test", first.clientSecret, null))
        assertNotNull(service.clientCredentials("stuvvion-test", second.clientSecret, null))
        clock.now = clock.now.plusSeconds(601)
        assertNull(service.clientCredentials("stuvvion-test", first.clientSecret, null))
        assertNotNull(service.clientCredentials("stuvvion-test", second.clientSecret, null))
    }

    @Test fun `rotation with no grace revokes the old secret at once`() = runTest {
        val first = createAccount()
        val second = assertNotNull(service.rotate("admin-1", "stuvvion-test", 0))
        assertNull(service.clientCredentials("stuvvion-test", first.clientSecret, null))
        assertNotNull(service.clientCredentials("stuvvion-test", second.clientSecret, null))
    }

    @Test fun `secret is never stored in clear and is shown only on creation`() = runTest {
        val created = createAccount()
        val stored = repo.map.getValue("stuvvion-test")
        assertFalse(stored.secretHash.contains(created.clientSecret))
        assertTrue(created.clientSecret.startsWith("sas_"))
        assertTrue(audit.records.none { r -> r.metadata.values.any { it.contains(created.clientSecret) } })
    }

    @Test fun `a token from another audience or issuer or an expired token is rejected`() = runTest {
        val created = createAccount()
        val token = assertNotNull(service.clientCredentials("stuvvion-test", created.clientSecret, null))
        val valid = ServiceJwtDecoder(keys.publicKey, "iss-service", "aud-test")
        assertNotNull(valid.decode(token.accessToken).block())

        val wrongAudience = ServiceJwtDecoder(keys.publicKey, "iss-service", "other-aud")
        assertFailsWith<JwtException> { wrongAudience.decode(token.accessToken).block() }
        val wrongIssuer = ServiceJwtDecoder(keys.publicKey, "other-iss", "aud-test")
        assertFailsWith<JwtException> { wrongIssuer.decode(token.accessToken).block() }

        // Issued one hour ago: well past the 300 s lifetime and any clock skew.
        clock.now = Instant.now().minusSeconds(3600)
        val expired = assertNotNull(service.clientCredentials("stuvvion-test", created.clientSecret, null))
        assertFailsWith<JwtException> { valid.decode(expired.accessToken).block() }
    }
}