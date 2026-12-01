package org.stuvvion.management.adminauth

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import org.stuvvion.management.adminauth.application.port.output.AccessTokenIssuer
import org.stuvvion.management.adminauth.application.port.output.AdminSessionRepository
import org.stuvvion.management.adminauth.application.port.output.AdminUserRepository
import org.stuvvion.management.adminauth.application.port.output.OneTimeTokenRepository
import org.stuvvion.management.adminauth.application.port.output.PasswordHasher
import org.stuvvion.management.adminauth.application.port.output.RecoveryCodeRepository
import org.stuvvion.management.adminauth.application.port.output.SecretCipher
import org.stuvvion.management.adminauth.domain.model.AdminSession
import org.stuvvion.management.adminauth.domain.model.AdminUser
import org.stuvvion.management.adminauth.domain.model.TokenPurpose

internal class TestClock(var now: Instant = Instant.parse("2026-11-21T12:00:00Z")) : Clock() {
    override fun getZone(): ZoneId = ZoneId.of("UTC")
    override fun withZone(zone: ZoneId?): Clock = this
    override fun instant(): Instant = now
}

internal class FakeUsers : AdminUserRepository {
    val map = linkedMapOf<UUID, AdminUser>()
    override suspend fun findByEmail(email: String) = map.values.firstOrNull { it.email == email }
    override suspend fun findById(id: UUID) = map[id]
    override suspend fun insert(user: AdminUser) { map[user.id] = user }
    override suspend fun update(user: AdminUser) { map[user.id] = user }
    override suspend fun registerFailedLogin(id: java.util.UUID, maxAttempts: Int, lockedUntil: java.time.Instant, now: java.time.Instant) {
        val u = map[id] ?: return
        val failed = u.failedAttempts + 1
        map[id] = if (failed >= maxAttempts) u.copy(failedAttempts = 0, lockedUntil = lockedUntil, updatedAt = now) else u.copy(failedAttempts = failed, updatedAt = now)
    }
    override suspend fun registerSuccessfulLogin(id: java.util.UUID, now: java.time.Instant) {
        val u = map[id] ?: return
        map[id] = u.copy(failedAttempts = 0, lockedUntil = null, lastLoginAt = now, updatedAt = now)
    }
    override suspend fun list(limit: Int) = map.values.take(limit)
    override suspend fun count() = map.size.toLong()
    override suspend fun countActiveWithRole(role: String) = map.values.count { it.enabled && role in it.roles }.toLong()
}

internal class FakeSessions(private val clock: TestClock) : AdminSessionRepository {
    val map = linkedMapOf<UUID, AdminSession>()
    override suspend fun insert(session: AdminSession) { map[session.id] = session }
    override suspend fun findById(id: UUID) = map[id]
    override suspend fun findByRefreshHash(hash: String) = map.values.firstOrNull { it.refreshHash == hash }
    override suspend fun findByPreviousRefreshHash(hash: String) = map.values.firstOrNull { it.previousRefreshHash == hash }
    override suspend fun rotate(id: UUID, oldHash: String, newHash: String, now: Instant, newExpiry: Instant): Boolean {
        val s = map[id] ?: return false
        if (s.refreshHash != oldHash || s.revokedAt != null || !s.expiresAt.isAfter(now)) return false
        map[id] = s.copy(previousRefreshHash = s.refreshHash, refreshHash = newHash, lastUsedAt = now, expiresAt = newExpiry)
        return true
    }
    override suspend fun revoke(id: UUID, userId: UUID, reason: String, now: Instant): Boolean {
        val s = map[id]?.takeIf { it.userId == userId && it.revokedAt == null } ?: return false
        map[id] = s.copy(revokedAt = now); return true
    }
    override suspend fun revokeAll(userId: UUID, exceptId: UUID?, reason: String, now: Instant): Long {
        var n = 0L
        map.values.filter { it.userId == userId && it.revokedAt == null && it.id != exceptId }.forEach { map[it.id] = it.copy(revokedAt = now); n++ }
        return n
    }
    override suspend fun listActive(userId: UUID, now: Instant) = map.values.filter { it.userId == userId && it.revokedAt == null && it.expiresAt.isAfter(now) }
    override suspend fun purge(before: Instant) = 0L
    override suspend fun isActive(id: UUID, now: Instant) = map[id]?.let { it.revokedAt == null && it.expiresAt.isAfter(now) } ?: false
}

internal class FakeTokens : OneTimeTokenRepository {
    private data class T(val userId: UUID, val purpose: TokenPurpose, val exp: Instant, var used: Boolean = false)
    private val map = mutableMapOf<String, T>()
    override suspend fun insert(userId: UUID, purpose: TokenPurpose, tokenHash: String, expiresAt: Instant, now: Instant) { map[tokenHash] = T(userId, purpose, expiresAt) }
    override suspend fun consume(tokenHash: String, purpose: TokenPurpose, now: Instant): UUID? =
        map[tokenHash]?.takeIf { it.purpose == purpose && !it.used && it.exp.isAfter(now) }?.also { it.used = true }?.userId
    override suspend fun peek(tokenHash: String, purpose: TokenPurpose, now: Instant): UUID? =
        map[tokenHash]?.takeIf { it.purpose == purpose && !it.used && it.exp.isAfter(now) }?.userId
    override suspend fun purge(before: Instant) = 0L
    override suspend fun invalidateAll(userId: UUID, purpose: TokenPurpose) { map.values.removeIf { it.userId == userId && it.purpose == purpose } }
}

internal class FakeRecovery : RecoveryCodeRepository {
    val codes = mutableMapOf<UUID, MutableMap<String, Boolean>>()
    override suspend fun replaceAll(userId: UUID, hashes: List<String>) { codes[userId] = hashes.associateWith { false }.toMutableMap() }
    override suspend fun consume(userId: UUID, hash: String): Boolean {
        val m = codes[userId] ?: return false
        if (m[hash] != false) return false
        m[hash] = true; return true
    }
    override suspend fun remaining(userId: UUID) = codes[userId]?.count { !it.value } ?: 0
    override suspend fun deleteAll(userId: UUID) { codes.remove(userId) }
}

internal class PlainHasher : PasswordHasher {
    override fun hash(raw: String) = "h:$raw"
    override fun matches(raw: String, hash: String?) = hash != null && hash == "h:$raw"
}

internal class NoopCipher : SecretCipher {
    override fun encrypt(plain: String) = "enc:$plain"
    override fun decrypt(cipher: String) = cipher.removePrefix("enc:")
}

internal class FakeIssuer : AccessTokenIssuer {
    override val ttlSeconds = 900L
    override fun issue(user: AdminUser, sessionId: UUID) = "access-${user.id}-$sessionId"
}
