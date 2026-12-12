package org.stuvvion.management.credentials.application.service

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.credentials.api.CredentialContributor
import org.stuvvion.management.credentials.api.CredentialDefinition
import org.stuvvion.management.credentials.api.CredentialResolver
import org.stuvvion.management.credentials.application.port.input.ManageCredentials
import org.stuvvion.management.credentials.application.port.output.BootstrapValues
import org.stuvvion.management.credentials.application.port.output.CredentialCipher
import org.stuvvion.management.credentials.application.port.output.CredentialStore
import org.stuvvion.management.credentials.application.result.CredentialChangePage
import org.stuvvion.management.credentials.application.result.CredentialView
import org.stuvvion.management.credentials.domain.model.CredentialChange
import org.stuvvion.management.credentials.domain.model.CredentialChangeAction
import org.stuvvion.management.credentials.domain.model.CredentialSource
import org.stuvvion.management.credentials.domain.model.StoredCredential
import org.stuvvion.management.credentials.domain.service.CredentialMasking
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor

/**
 * Credentials and integration settings managed from Manager. Resolution order: value saved here (encrypted when secret) and,
 * when there is none, the bootstrap value from the environment. Every change is written to an append-only history and to the
 * platform audit log, with the actor, the reason and the time; secret values never leave this service in clear except through
 * [CredentialResolver] to the integration that needs them.
 */
class CredentialService(
    contributors: List<CredentialContributor>,
    private val store: CredentialStore,
    private val cipher: CredentialCipher,
    private val bootstrap: BootstrapValues,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val cacheTtl: Duration = Duration.ofSeconds(30),
) : ManageCredentials, CredentialResolver {

    private val definitions: Map<String, CredentialDefinition> = contributors.flatMap { it.definitions() }
        .groupBy { it.key }
        .mapValues { (key, defs) -> require(defs.size == 1) { "credential $key is declared more than once" }; defs.single() }
        .toSortedMap()

    private val lock = Mutex()
    @Volatile private var snapshot: Snapshot? = null

    private class Snapshot(val rows: Map<String, StoredCredential>, val loadedAt: Instant)

    // --- CredentialResolver -------------------------------------------------------------------------------------------------------

    override suspend fun get(key: String): String? {
        val def = definitions[key] ?: return null
        val stored = rows()[key]
        return if (stored != null) reveal(stored) else bootstrapValue(def)
    }

    // --- ManageCredentials --------------------------------------------------------------------------------------------------------

    override suspend fun list(): List<CredentialView> {
        val rows = rows(forceReload = true)
        return definitions.values.map { view(it, rows[it.key]) }
    }

    override suspend fun set(actor: Actor, key: String, value: String, reason: String, expectedVersion: Long?, correlationId: String?): CredentialView {
        val def = definitions[key] ?: throw NotFoundException("credential")
        val clean = if (def.secret) value else value.trim()
        def.rejection(clean)?.let { throw InvalidInputException(it) }
        val why = cleanReason(reason)
        val now = clock.instant()
        val saved = tx.inTransaction {
            val current = store.find(key)
            val base = current?.version ?: 0L
            if (expectedVersion != null && expectedVersion != base) throw ConflictException("credential was changed by someone else; reload and retry")
            val row = StoredCredential(
                key = key, secret = def.secret,
                value = if (def.secret) cipher.encrypt(clean, key) else clean,
                keyId = if (def.secret) cipher.keyId else null,
                hint = if (def.secret) CredentialMasking.hint(clean) else null,
                version = base + 1, updatedBy = actor.id, updatedAt = now,
            )
            if (!store.save(row, base)) throw ConflictException("credential was changed by someone else; reload and retry")
            store.appendChange(change(row, CredentialChangeAction.SET, actor, why, if (def.secret) null else clean, correlationId, now))
            row
        }
        invalidate()
        audit.record(auditRecord(actor, "credentials.set", key, correlationId, why, saved.version))
        return view(def, saved)
    }

    override suspend fun clear(actor: Actor, key: String, reason: String, expectedVersion: Long?, correlationId: String?): CredentialView {
        val def = definitions[key] ?: throw NotFoundException("credential")
        val why = cleanReason(reason)
        val now = clock.instant()
        tx.inTransaction {
            val current = store.find(key) ?: throw NotFoundException("saved value")
            if (expectedVersion != null && expectedVersion != current.version) throw ConflictException("credential was changed by someone else; reload and retry")
            if (!store.delete(key, current.version)) throw ConflictException("credential was changed by someone else; reload and retry")
            store.appendChange(change(current.copy(version = current.version + 1, hint = null), CredentialChangeAction.CLEAR, actor, why, null, correlationId, now))
        }
        invalidate()
        audit.record(auditRecord(actor, "credentials.clear", key, correlationId, why, null))
        return view(def, null)
    }

    override suspend fun history(key: String?, cursor: CredentialChangePage.Cursor?, limit: Int): CredentialChangePage {
        if (key != null && key !in definitions) throw NotFoundException("credential")
        val size = limit.coerceIn(1, 200)
        val items = store.listChanges(key, cursor?.let { it.occurredAt to it.id }, size + 1)
        val page = items.take(size)
        return CredentialChangePage(page, if (items.size > size) page.last().let { CredentialChangePage.Cursor(it.occurredAt, it.id) } else null)
    }

    // --- internals ----------------------------------------------------------------------------------------------------------------

    private suspend fun rows(forceReload: Boolean = false): Map<String, StoredCredential> {
        val now = clock.instant()
        snapshot?.takeIf { !forceReload && it.loadedAt.plus(cacheTtl).isAfter(now) }?.let { return it.rows }
        return lock.withLock {
            snapshot?.takeIf { !forceReload && it.loadedAt.plus(cacheTtl).isAfter(now) }?.rows
                ?: store.findAll().associateBy { it.key }.also { snapshot = Snapshot(it, now) }
        }
    }

    private fun invalidate() { snapshot = null }

    /** A value that cannot be decrypted (wrong or rotated key) is treated as missing; the cipher adapter logs the failure. */
    private fun reveal(stored: StoredCredential): String? =
        if (!stored.secret) stored.value
        else runCatching { cipher.decrypt(stored.value, stored.keyId ?: return null, stored.key) }.getOrNull()

    private fun bootstrapValue(def: CredentialDefinition): String? = def.bootstrapProperty?.let { bootstrap.get(it) }?.takeIf { it.isNotBlank() }

    private fun view(def: CredentialDefinition, stored: StoredCredential?): CredentialView {
        if (stored != null) {
            return CredentialView(
                def, CredentialSource.DATABASE, configured = true,
                value = if (def.secret) null else stored.value,
                masked = if (def.secret) CredentialMasking.masked(stored.hint) else null,
                version = stored.version, updatedBy = stored.updatedBy, updatedAt = stored.updatedAt,
            )
        }
        val env = bootstrapValue(def)
        return CredentialView(
            def, if (env == null) CredentialSource.UNSET else CredentialSource.ENVIRONMENT, configured = env != null,
            value = if (def.secret) null else env,
            masked = if (def.secret && env != null) CredentialMasking.masked(CredentialMasking.hint(env)) else null,
            version = 0, updatedBy = null, updatedAt = null,
        )
    }

    private fun cleanReason(reason: String): String {
        val r = reason.trim()
        if (r.length < 3 || r.length > 500) throw InvalidInputException("reason must be between 3 and 500 characters")
        return r
    }

    private fun change(row: StoredCredential, action: CredentialChangeAction, actor: Actor, reason: String, preview: String?, correlationId: String?, now: Instant) =
        CredentialChange(UUID.randomUUID(), row.key, action, row.version, actor.id, reason, row.hint, preview, correlationId, now)

    private fun auditRecord(actor: Actor, action: String, key: String, correlationId: String?, reason: String, version: Long?) = AuditRecord(
        actor, action, "credential", key, null, AuditOutcome.SUCCESS, correlationId,
        buildMap { put("reason", reason.take(200)); version?.let { put("version", it.toString()) } },
    )
}
