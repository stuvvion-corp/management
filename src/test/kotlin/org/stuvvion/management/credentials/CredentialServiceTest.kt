package org.stuvvion.management.credentials

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.Base64
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.stuvvion.management.credentials.adapter.output.security.AesGcmCredentialCipher
import org.stuvvion.management.credentials.api.CredentialContributor
import org.stuvvion.management.credentials.api.CredentialDefinition
import org.stuvvion.management.credentials.application.port.output.BootstrapValues
import org.stuvvion.management.credentials.application.port.output.CredentialStore
import org.stuvvion.management.credentials.domain.model.CredentialChange
import org.stuvvion.management.credentials.domain.model.CredentialChangeAction
import org.stuvvion.management.credentials.domain.model.CredentialSource
import org.stuvvion.management.credentials.domain.model.StoredCredential
import org.stuvvion.management.credentials.application.service.CredentialService
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.support.PassThroughTx
import org.stuvvion.management.support.RecordingAudit

private class TestClock(var now: Instant = Instant.parse("2026-12-12T10:00:00Z")) : Clock() {
    override fun getZone(): ZoneId = ZoneId.of("UTC")
    override fun withZone(zone: ZoneId?): Clock = this
    override fun instant(): Instant = now
}

private class MemoryCredentialStore : CredentialStore {
    val rows = linkedMapOf<String, StoredCredential>()
    val changes = mutableListOf<CredentialChange>()
    var reads = 0

    override suspend fun findAll(): List<StoredCredential> { reads++; return rows.values.toList() }
    override suspend fun find(key: String) = rows[key]
    override suspend fun save(credential: StoredCredential, expectedVersion: Long): Boolean {
        val current = rows[credential.key]
        if ((current?.version ?: 0L) != expectedVersion) return false
        rows[credential.key] = credential
        return true
    }
    override suspend fun delete(key: String, expectedVersion: Long): Boolean =
        if (rows[key]?.version == expectedVersion) { rows.remove(key); true } else false
    override suspend fun appendChange(change: CredentialChange) { changes += change }
    override suspend fun listChanges(key: String?, before: Pair<Instant, UUID>?, limit: Int) =
        changes.filter { key == null || it.key == key }.sortedByDescending { it.occurredAt }
            .filter { before == null || it.occurredAt < before.first }.take(limit)
}

class CredentialServiceTest {
    private val masterKey = Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() })
    private val apiKey = CredentialDefinition("resend.api_key", "mail", "Resend", secret = true, bootstrapProperty = "p.resend", envVar = "RESEND_API_KEY",
        pattern = Regex("^re_[A-Za-z0-9_-]{8,}$"))
    private val provider = CredentialDefinition("mail.provider", "mail", "Proveedor", secret = false, bootstrapProperty = "p.provider", allowedValues = listOf("resend", "smtp"))
    private val admin = Actor("admin-1", ActorType.PLATFORM_USER)

    private val store = MemoryCredentialStore()
    private val audit = RecordingAudit()
    private val clock = TestClock()
    private val env = mutableMapOf<String, String>()
    private val cipher = AesGcmCredentialCipher("k1", masterKey)
    private val service = CredentialService(
        listOf(object : CredentialContributor { override fun definitions() = listOf(apiKey, provider) }),
        store, cipher, BootstrapValues { env[it] }, audit, PassThroughTx, clock, Duration.ofSeconds(30),
    )

    @Test
    fun `environment value is used until a value is saved from Manager`() = runTest {
        env["p.resend"] = "re_from_env_123456789"
        assertEquals("re_from_env_123456789", service.get("resend.api_key"))
        assertEquals(CredentialSource.ENVIRONMENT, service.list().first { it.definition.key == "resend.api_key" }.source)

        service.set(admin, "resend.api_key", "re_saved_in_manager_0001", "rotación inicial", 0, "corr-1")

        assertEquals("re_saved_in_manager_0001", service.get("resend.api_key"))
        val view = service.list().first { it.definition.key == "resend.api_key" }
        assertEquals(CredentialSource.DATABASE, view.source)
        assertNull(view.value, "secret values are never exposed")
        assertEquals("••••••••0001", view.masked)
    }

    @Test
    fun `secrets are stored encrypted and history never holds them`() = runTest {
        service.set(admin, "resend.api_key", "re_super_secret_value_abcd", "alta", null, null)
        val row = store.rows.getValue("resend.api_key")
        assertFalse(row.value.contains("re_super_secret"), "stored value must be ciphertext")
        assertEquals("k1", row.keyId)
        val change = store.changes.single()
        assertEquals(CredentialChangeAction.SET, change.action)
        assertNull(change.valuePreview)
        assertEquals("admin-1", change.actorId)
        assertEquals("alta", change.reason)
        val record = audit.records.single()
        assertEquals("credentials.set", record.action)
        assertFalse(record.metadata.values.any { it.contains("re_super_secret") })
    }

    @Test
    fun `plain settings are validated and their new value is kept in the history`() = runTest {
        assertFailsWith<InvalidInputException> { service.set(admin, "mail.provider", "sendgrid", "cambio", null, null) }
        service.set(admin, "mail.provider", "smtp", "volver a SMTP", null, null)
        assertEquals("smtp", service.get("mail.provider"))
        assertEquals("smtp", store.changes.single().valuePreview)
    }

    @Test
    fun `invalid secret format, unknown key and missing reason are rejected`() = runTest {
        assertFailsWith<InvalidInputException> { service.set(admin, "resend.api_key", "not-a-resend-key", "motivo", null, null) }
        assertFailsWith<NotFoundException> { service.set(admin, "unknown.key", "x", "motivo", null, null) }
        assertFailsWith<InvalidInputException> { service.set(admin, "mail.provider", "smtp", " ", null, null) }
        assertTrue(store.changes.isEmpty())
    }

    @Test
    fun `stale version is a conflict`() = runTest {
        service.set(admin, "mail.provider", "smtp", "primero", 0, null)
        assertFailsWith<ConflictException> { service.set(admin, "mail.provider", "resend", "segundo", 0, null) }
        service.set(admin, "mail.provider", "resend", "segundo", 1, null)
        assertEquals("resend", service.get("mail.provider"))
    }

    @Test
    fun `clearing falls back to the environment and is audited`() = runTest {
        env["p.provider"] = "smtp"
        service.set(admin, "mail.provider", "resend", "probar API", null, null)
        assertEquals("resend", service.get("mail.provider"))
        service.clear(admin, "mail.provider", "volver al .env", 1, null)
        assertEquals("smtp", service.get("mail.provider"))
        assertEquals(listOf(CredentialChangeAction.SET, CredentialChangeAction.CLEAR), store.changes.map { it.action })
        assertEquals("credentials.clear", audit.records.last().action)
    }

    @Test
    fun `resolved values are cached for the TTL`() = runTest {
        service.get("mail.provider"); service.get("mail.provider")
        assertEquals(1, store.reads)
        clock.now = clock.now.plusSeconds(31)
        service.get("mail.provider")
        assertEquals(2, store.reads)
    }

    @Test
    fun `ciphertext is bound to its key and to the master key`() {
        val c = cipher.encrypt("re_value_123456789", "resend.api_key")
        assertEquals("re_value_123456789", cipher.decrypt(c, "k1", "resend.api_key"))
        assertFailsWith<IllegalStateException> { cipher.decrypt(c, "k1", "smtp.password") }
        val other = AesGcmCredentialCipher("k2", Base64.getEncoder().encodeToString(ByteArray(32) { 7 }), mapOf("k1" to masterKey))
        assertEquals("re_value_123456789", other.decrypt(c, "k1", "resend.api_key"), "previous key still decrypts during rotation")
        assertFailsWith<IllegalStateException> { other.decrypt(c, "k9", "resend.api_key") }
    }
}
