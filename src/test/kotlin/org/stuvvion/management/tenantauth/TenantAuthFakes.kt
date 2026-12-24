package org.stuvvion.management.tenantauth

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import org.stuvvion.management.catalog.api.ApplicationDirectory
import org.stuvvion.management.catalog.api.model.ApplicationRef
import org.stuvvion.management.entitlements.api.TenantSubscriptionsApi
import org.stuvvion.management.entitlements.api.model.TenantSubscriptionView
import org.stuvvion.management.organizations.api.OrganizationProvisioner
import org.stuvvion.management.organizations.api.model.OrganizationRef
import org.stuvvion.management.tenantauth.application.port.output.TenantAccessTokenIssuer
import org.stuvvion.management.tenantauth.application.port.output.TenantMailer
import org.stuvvion.management.tenantauth.application.port.output.TenantPasswordHasher
import org.stuvvion.management.tenantauth.application.port.output.TenantSessionRepository
import org.stuvvion.management.tenantauth.application.port.output.TenantTokenRepository
import org.stuvvion.management.tenantauth.application.port.output.TenantUserRepository
import org.stuvvion.management.tenantauth.domain.model.TenantSession
import org.stuvvion.management.tenantauth.domain.model.TenantTokenPurpose
import org.stuvvion.management.tenantauth.domain.model.TenantUser

internal class TenantTestClock(var now: Instant = Instant.parse("2026-11-24T12:00:00Z")) : Clock() {
    override fun getZone(): ZoneId = ZoneId.of("UTC")
    override fun withZone(zone: ZoneId?): Clock = this
    override fun instant(): Instant = now
}

internal class FakeTenantUsers : TenantUserRepository {
    val map = linkedMapOf<UUID, TenantUser>()
    override suspend fun findByEmail(email: String) = map.values.firstOrNull { it.email == email }
    override suspend fun findById(id: UUID) = map[id]
    override suspend fun insert(user: TenantUser) { map[user.id] = user }
    override suspend fun update(user: TenantUser) { map[user.id] = user }
    override suspend fun registerFailedLogin(id: java.util.UUID, maxAttempts: Int, lockedUntil: java.time.Instant, now: java.time.Instant) {
        val u = map[id] ?: return
        val failed = u.failedAttempts + 1
        map[id] = if (failed >= maxAttempts) u.copy(failedAttempts = 0, lockedUntil = lockedUntil, updatedAt = now) else u.copy(failedAttempts = failed, updatedAt = now)
    }
    override suspend fun registerSuccessfulLogin(id: java.util.UUID, now: java.time.Instant) {
        val u = map[id] ?: return
        map[id] = u.copy(failedAttempts = 0, lockedUntil = null, lastLoginAt = now, updatedAt = now)
    }
    override suspend fun listByOrganization(organizationId: UUID, limit: Int) = map.values.filter { it.organizationId == organizationId }.take(limit)
}

internal class FakeTenantSessions : TenantSessionRepository {
    val map = linkedMapOf<UUID, TenantSession>()
    override suspend fun insert(session: TenantSession) { map[session.id] = session }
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
    override suspend fun purge(before: Instant) = 0L
    override suspend fun isActive(id: UUID, now: Instant) = map[id]?.let { it.revokedAt == null && it.expiresAt.isAfter(now) } ?: false
}

internal class FakeTenantTokens : TenantTokenRepository {
    data class T(val userId: UUID, val purpose: TenantTokenPurpose, val appKey: String?, val exp: Instant, var used: Boolean = false)
    val map = mutableMapOf<String, T>()
    override suspend fun insert(userId: UUID, purpose: TenantTokenPurpose, appKey: String?, tokenHash: String, expiresAt: Instant, now: Instant) { map[tokenHash] = T(userId, purpose, appKey, expiresAt) }
    override suspend fun consume(tokenHash: String, purpose: TenantTokenPurpose, now: Instant): UUID? =
        map[tokenHash]?.takeIf { it.purpose == purpose && !it.used && it.exp.isAfter(now) }?.also { it.used = true }?.userId
    override suspend fun consumeLaunch(tokenHash: String, now: Instant): Pair<UUID, String>? =
        map[tokenHash]?.takeIf { it.purpose == TenantTokenPurpose.APP_LAUNCH && !it.used && it.exp.isAfter(now) }?.also { it.used = true }?.let { it.userId to it.appKey!! }
    override suspend fun peek(tokenHash: String, purpose: TenantTokenPurpose, now: Instant): UUID? =
        map[tokenHash]?.takeIf { it.purpose == purpose && !it.used && it.exp.isAfter(now) }?.userId
    override suspend fun invalidateAll(userId: UUID, purpose: TenantTokenPurpose) { map.values.removeIf { it.userId == userId && it.purpose == purpose } }
    override suspend fun purge(before: Instant) = 0L
}

internal class PlainTenantHasher : TenantPasswordHasher {
    override fun hash(raw: String) = "h:$raw"
    override fun matches(raw: String, hash: String?) = hash != null && hash == "h:$raw"
}

internal class FakeTenantIssuer : TenantAccessTokenIssuer {
    override val ttlSeconds = 900L
    var lastScopes: Set<String> = emptySet()
    override fun issue(user: TenantUser, sessionId: UUID, scopes: Set<String>): String { lastScopes = scopes; return "access-${user.id}-$sessionId" }
}

internal class TenantMailbox : TenantMailer {
    val verifications = mutableListOf<Pair<String, String>>()
    val resets = mutableListOf<Pair<String, String>>()
    val invitations = mutableListOf<Pair<String, String>>()
    override suspend fun sendEmailVerification(email: String, name: String, token: String) { verifications += email to token }
    override suspend fun sendPasswordReset(email: String, name: String, token: String) { resets += email to token }
    override suspend fun sendInvitation(email: String, name: String, organizationName: String, inviterName: String, token: String) { invitations += email to token }
}

internal class FakeOrganizations : OrganizationProvisioner {
    val orgs = linkedMapOf<UUID, OrganizationRef>()
    override suspend fun createForCustomer(name: String, actorId: String, correlationId: String?): OrganizationRef =
        OrganizationRef(UUID.randomUUID(), name.lowercase().replace(' ', '-'), name, true).also { orgs[it.id] = it }
    override suspend fun find(id: UUID) = orgs[id]
}

internal class FakeApplications : ApplicationDirectory {
    override suspend fun listActive() = listOf(ApplicationRef("stuvgraph", "StuvGraph", "CMS"), ApplicationRef("stuvcommerce", "StuvCommerce", "ECOMMERCE"))
}

internal class FakeSubscriptions : TenantSubscriptionsApi {
    val live = mutableMapOf<Pair<UUID, String>, TenantSubscriptionView>()
    override suspend fun listLive(organizationId: UUID) = live.filterKeys { it.first == organizationId }.values.toList()
    override suspend fun findLive(organizationId: UUID, appKey: String) = live[organizationId to appKey]
    override suspend fun subscribe(organizationId: UUID, appKey: String, planVersionId: UUID, trialDays: Int, actorId: String, correlationId: String?): TenantSubscriptionView =
        TenantSubscriptionView(UUID.randomUUID(), appKey, planVersionId, if (trialDays > 0) "TRIAL" else "ACTIVE", null, null, false).also { live[organizationId to appKey] = it }
    override suspend fun changePlan(organizationId: UUID, appKey: String, planVersionId: UUID, immediately: Boolean, actorId: String, correlationId: String?): TenantSubscriptionView {
        val cur = live[organizationId to appKey] ?: throw org.stuvvion.management.shared.domain.exception.NotFoundException("subscription")
        return (if (immediately) cur.copy(planVersionId = planVersionId) else cur.copy(pendingPlanVersionId = planVersionId)).also { live[organizationId to appKey] = it }
    }
    override suspend fun confirmPayment(organizationId: UUID, appKey: String, actorId: String, correlationId: String?) {
        live[organizationId to appKey]?.takeIf { it.status == "PENDING_PAYMENT" }?.let { live[organizationId to appKey] = it.copy(status = "ACTIVE") }
    }
    override suspend fun renewPeriod(organizationId: UUID, appKey: String, expectedPeriodEnd: Instant, actorId: String, correlationId: String?) =
        live[organizationId to appKey] ?: throw org.stuvvion.management.shared.domain.exception.NotFoundException("subscription")
}
