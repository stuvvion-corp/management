package org.stuvvion.management.approvals

import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.stuvvion.management.approvals.domain.model.ApprovalRequest
import org.stuvvion.management.approvals.domain.model.ApprovalStatus
import org.stuvvion.management.shared.domain.exception.ForbiddenOperationException
import org.stuvvion.management.shared.domain.service.PlatformRoleScopes

class ApprovalSelfApproveTest {
    private val now = Instant.parse("2026-12-03T10:00:00Z")
    private fun pending(by: String) = ApprovalRequest.create(UUID.randomUUID(), "impersonation.start", "user", "u-1", null, by, "customer asked for support", null, now)

    @Test fun `a regular requester cannot decide their own request`() {
        assertFailsWith<ForbiddenOperationException> { pending("admin-1").decide(true, "admin-1", null, now) }
    }

    @Test fun `a self-approved request is approved and still single use`() {
        val approved = pending("root").selfApproved(now)
        assertEquals(ApprovalStatus.APPROVED, approved.status)
        assertEquals("root", approved.decidedBy)
        val consumed = approved.consume("impersonation.start", "user", "u-1", "root", now)
        assertEquals(ApprovalStatus.CONSUMED, consumed.status)
    }

    @Test fun `a self-approved request is bound to its requester`() {
        val approved = pending("root").selfApproved(now)
        assertFailsWith<org.stuvvion.management.shared.domain.exception.ConflictException> { approved.consume("impersonation.start", "user", "u-1", "someone-else", now) }
    }

    @Test fun `only the super admin role carries the self-approve scope`() {
        val self = PlatformRoleScopes.SELF_APPROVE_SCOPE
        assertEquals(true, self in PlatformRoleScopes.scopesFor(listOf(PlatformRoleScopes.SUPERADMIN)))
        assertEquals(false, self in PlatformRoleScopes.scopesFor(listOf(PlatformRoleScopes.ADMIN)))
        assertEquals(false, self in PlatformRoleScopes.scopesFor(listOf(PlatformRoleScopes.BILLING, PlatformRoleScopes.SUPPORT)))
    }
}
