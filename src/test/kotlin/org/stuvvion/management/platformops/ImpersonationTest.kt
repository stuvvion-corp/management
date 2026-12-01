package org.stuvvion.management.platformops

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.stuvvion.management.approvals.api.ApprovalApi
import org.stuvvion.management.impersonation.adapter.output.access.ConfigProtectedPrincipalGuard
import org.stuvvion.management.impersonation.application.command.StartImpersonationCommand
import org.stuvvion.management.impersonation.application.port.output.ImpersonationReader
import org.stuvvion.management.impersonation.application.port.output.ImpersonationRepository
import org.stuvvion.management.impersonation.application.query.ListImpersonationsQuery
import org.stuvvion.management.impersonation.application.service.ImpersonationService
import org.stuvvion.management.impersonation.domain.model.ImpersonationSession
import org.stuvvion.management.impersonation.domain.model.ImpersonationStatus
import org.stuvvion.management.impersonation.domain.service.ImpersonationTokens
import org.stuvvion.management.organizations.api.OrganizationLookup
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.ForbiddenOperationException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.support.PassThroughTx
import org.stuvvion.management.support.RecordingAudit

class ImpersonationTest {
    private val org = UUID.randomUUID()
    private val clock = Clock.fixed(Instant.parse("2026-11-14T10:00:00Z"), ZoneOffset.UTC)
    private val admin = Actor("admin-1", ActorType.PLATFORM_USER)

    private class Store : ImpersonationRepository, ImpersonationReader {
        val rows = mutableMapOf<UUID, ImpersonationSession>()
        override suspend fun insert(session: ImpersonationSession): ImpersonationSession {
            if (rows.values.any { it.actorId == session.actorId && it.status == ImpersonationStatus.ACTIVE }) throw ConflictException("active")
            rows[session.id] = session; return session
        }
        override suspend fun findById(id: UUID) = rows[id]
        override suspend fun findByTokenHash(hash: String) = rows.values.firstOrNull { it.tokenHash == hash }
        override suspend fun close(session: ImpersonationSession): ImpersonationSession? {
            if (rows[session.id]?.status != ImpersonationStatus.ACTIVE) return null
            rows[session.id] = session; return session
        }
        override suspend fun expireDue(now: Instant): Long = 0
        override suspend fun list(query: ListImpersonationsQuery) = rows.values.toList()
    }

    private val approvals = object : ApprovalApi {
        var consumed = 0
        override suspend fun consume(approvalId: UUID, action: String, targetType: String, targetId: String, requestedBy: String) { consumed++ }
    }
    private val orgs = object : OrganizationLookup {
        override suspend fun exists(id: UUID) = id == org
        override suspend fun isActive(id: UUID) = id == org
    }

    private fun service(store: Store, audit: RecordingAudit = RecordingAudit(), requireApproval: Boolean = false) =
        ImpersonationService(store, store, ConfigProtectedPrincipalGuard(setOf("root-admin")), orgs, approvals, requireApproval, audit, PassThroughTx, clock)

    private fun cmd(user: String = "tenant-user", reason: String = "support ticket 4412", minutes: Long? = 10, approval: UUID? = null) =
        StartImpersonationCommand(user, org, "stuvgraph", reason, minutes, approval, "JUnit")

    /** Inline, so the block can call suspend functions from the enclosing runTest. */
    private inline fun <reified T : Throwable> assertFailure(block: () -> Unit): T {
        try {
            block()
        } catch (e: Throwable) {
            if (e is T) return e
            throw AssertionError("Expected ${T::class.simpleName} but got ${e::class.simpleName}", e)
        }
        throw AssertionError("Expected ${T::class.simpleName} but nothing was thrown")
    }

    @Test fun `token is opaque, random and only its hash is stored`() = runTest {
        val store = Store()
        val started = service(store).start(cmd(), admin, null)
        assertTrue(started.grantToken.startsWith("imp_"))
        assertNotEquals(started.grantToken, started.session.tokenHash)
        assertEquals(ImpersonationTokens.hash(started.grantToken), store.rows.values.single().tokenHash)
    }

    @Test fun `cannot impersonate a platform admin or oneself, and the denial is audited`() = runTest {
        val audit = RecordingAudit()
        val s = service(Store(), audit)
        assertFailure<ForbiddenOperationException> { s.start(cmd(user = "root-admin"), admin, null) }
        assertFailure<ForbiddenOperationException> { s.start(cmd(user = "admin-1"), admin, null) }
        assertTrue(audit.records.isNotEmpty())
    }

    @Test fun `reason and duration are enforced`() = runTest {
        val s = service(Store())
        assertFailure<InvalidInputException> { s.start(cmd(reason = "short"), admin, null) }
        assertFailure<InvalidInputException> { s.start(cmd(minutes = 31), admin, null) }
    }

    @Test fun `one active session per administrator`() = runTest {
        val s = service(Store())
        s.start(cmd(), admin, null)
        assertFailure<ConflictException> { s.start(cmd(user = "other"), admin, null) }
    }

    @Test fun `validation is app scoped and uniform`() = runTest {
        val store = Store(); val s = service(store)
        val started = s.start(cmd(), admin, null)
        val ctx = s.validate(started.grantToken, "stuvgraph")
        assertEquals("admin-1", ctx.actorId); assertEquals("tenant-user", ctx.effectiveUserId)
        assertFailure<NotFoundException> { s.validate(started.grantToken, "stuvcommerce") }
        assertFailure<NotFoundException> { s.validate("imp_nope", "stuvgraph") }
    }

    @Test fun `ended session no longer validates and third parties need the revoke permission`() = runTest {
        val store = Store(); val s = service(store)
        val started = s.start(cmd(), admin, null)
        val other = Actor("admin-2", ActorType.PLATFORM_USER)
        assertFailure<NotFoundException> { s.end(started.session.id, other, false, null) }
        val ended = s.end(started.session.id, other, true, null)
        assertEquals(ImpersonationStatus.REVOKED, ended.status)
        assertFailure<NotFoundException> { s.validate(started.grantToken, "stuvgraph") }
    }

    @Test fun `approval is consumed when required`() = runTest {
        val s = service(Store(), requireApproval = true)
        assertFailure<InvalidInputException> { s.start(cmd(), admin, null) }
        s.start(cmd(approval = UUID.randomUUID()), admin, null)
        assertEquals(1, approvals.consumed)
    }
}