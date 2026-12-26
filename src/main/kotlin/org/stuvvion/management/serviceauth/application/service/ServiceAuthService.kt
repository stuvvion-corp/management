package org.stuvvion.management.serviceauth.application.service

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Clock
import java.time.Duration
import java.util.Base64
import java.util.UUID
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.serviceauth.application.port.input.IssueServiceToken
import org.stuvvion.management.serviceauth.application.port.input.ManageServiceAccounts
import org.stuvvion.management.serviceauth.application.port.output.ServiceAccountRepository
import org.stuvvion.management.serviceauth.application.port.output.ServiceTokenIssuer
import org.stuvvion.management.serviceauth.application.result.CreatedServiceAccount
import org.stuvvion.management.serviceauth.application.result.ServiceToken
import org.stuvvion.management.serviceauth.domain.model.ServiceAccount
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType

class ServiceAuthService(
    private val accounts: ServiceAccountRepository,
    private val tokens: ServiceTokenIssuer,
    private val audit: AuditRecorder,
    private val clock: Clock,
    private val maxFailedAttempts: Int = 10,
    private val lockDuration: Duration = Duration.ofMinutes(15),
) : IssueServiceToken, ManageServiceAccounts {
    private val random = SecureRandom()

    override suspend fun clientCredentials(clientId: String, clientSecret: String, requestedScopes: Set<String>?): ServiceToken? {
        val now = clock.instant()
        val account = accounts.findByClientId(clientId.trim().lowercase())
        if (account == null) {
            // Burn comparable time so unknown clients are not distinguishable by latency.
            MessageDigest.isEqual(hash(clientSecret).toByteArray(), hash("x").toByteArray())
            return null
        }
        if (!account.enabled || account.isLocked(now)) return null
        if (!account.matches(hash(clientSecret), now)) {
            accounts.registerFailure(account.clientId, maxFailedAttempts, now.plus(lockDuration), now)
            audit.record(record("service-auth.token", account.clientId, AuditOutcome.DENIED))
            return null
        }
        val granted = if (requestedScopes.isNullOrEmpty()) account.scopes else requestedScopes
        if (!account.scopes.containsAll(granted)) return null // never widen beyond what the account holds
        accounts.registerSuccess(account.clientId, now)
        return ServiceToken(tokens.issue(account, granted), tokens.ttlSeconds, granted)
    }

    override suspend fun create(actor: String, clientId: String, description: String, scopes: Set<String>, appKey: String?): CreatedServiceAccount {
        val id = clientId.trim().lowercase()
        require(CLIENT_ID.matches(id)) { "invalid clientId" }
        requireValidScopes(scopes)
        require(accounts.findByClientId(id) == null) { "service account already exists" }
        val secret = newSecret()
        val now = clock.instant()
        accounts.insert(
            ServiceAccount(UUID.randomUUID(), id, description.take(200), hash(secret), null, null, scopes, appKey?.trim()?.ifBlank { null },
                true, 0, null, null, null, now, now),
        )
        audit.record(record("service-auth.create", id, AuditOutcome.SUCCESS, actor, mapOf("scopes" to scopes.sorted().joinToString(" "))))
        return CreatedServiceAccount(id, secret, scopes)
    }

    override suspend fun rotate(actor: String, clientId: String, graceSeconds: Long): CreatedServiceAccount? {
        val id = clientId.trim().lowercase()
        val account = accounts.findByClientId(id) ?: return null
        val now = clock.instant()
        val secret = newSecret()
        val grace = graceSeconds.coerceIn(0, MAX_GRACE_SECONDS)
        accounts.rotateSecret(id, hash(secret), if (grace == 0L) null else now.plusSeconds(grace), now)
        audit.record(record("service-auth.rotate", id, AuditOutcome.SUCCESS, actor, mapOf("graceSeconds" to grace.toString())))
        return CreatedServiceAccount(id, secret, account.scopes)
    }

    override suspend fun update(actor: String, clientId: String, description: String, scopes: Set<String>, appKey: String?): ServiceAccount? {
        val id = clientId.trim().lowercase()
        requireValidScopes(scopes)
        if (!accounts.update(id, description.take(200), scopes, appKey?.trim()?.ifBlank { null }, clock.instant())) return null
        audit.record(record("service-auth.update", id, AuditOutcome.SUCCESS, actor, mapOf("scopes" to scopes.sorted().joinToString(" "), "appKey" to (appKey ?: ""))))
        return accounts.findByClientId(id)
    }

    private fun requireValidScopes(scopes: Set<String>) {
        require(scopes.isNotEmpty() && scopes.all { SCOPE.matches(it) }) { "invalid scopes" }
        require(scopes.none { it.startsWith(CREDENTIALS_SCOPE_PREFIX) }) { "credentials scopes cannot be granted to service accounts" }
    }

    override suspend fun setEnabled(actor: String, clientId: String, enabled: Boolean): Boolean {
        val id = clientId.trim().lowercase()
        val ok = accounts.setEnabled(id, enabled, clock.instant())
        if (ok) audit.record(record(if (enabled) "service-auth.enable" else "service-auth.disable", id, AuditOutcome.SUCCESS, actor))
        return ok
    }

    override suspend fun list(): List<ServiceAccount> = accounts.list(500)

    private fun newSecret(): String = "sas_" + Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))

    private fun hash(secret: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(secret.toByteArray(StandardCharsets.UTF_8)))

    private fun record(action: String, target: String, outcome: AuditOutcome, actor: String? = null, meta: Map<String, String> = emptyMap()) =
        AuditRecord(Actor(actor ?: target, if (actor == null) ActorType.SERVICE else ActorType.PLATFORM_USER), action, "service_account", target, null, outcome, null, meta)

    private companion object {
        val CLIENT_ID = Regex("^[a-z0-9][a-z0-9._-]{2,62}$")
        val SCOPE = Regex("^[a-z0-9:._-]{1,80}$")
        const val MAX_GRACE_SECONDS = 7L * 24 * 3600
        /** The credentials area is for human platform administrators only (audited per person). */
        const val CREDENTIALS_SCOPE_PREFIX = "credentials:"
    }
}
