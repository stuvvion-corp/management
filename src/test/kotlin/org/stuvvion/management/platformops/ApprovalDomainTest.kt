package org.stuvvion.management.platformops

import java.time.Duration
import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.stuvvion.management.approvals.domain.model.ApprovalRequest
import org.stuvvion.management.approvals.domain.model.ApprovalStatus
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.ForbiddenOperationException
import org.stuvvion.management.shared.domain.exception.InvalidInputException

class ApprovalDomainTest {
    private val now = Instant.parse("2026-11-14T10:00:00Z")
    private fun request(ttl: Duration? = Duration.ofMinutes(30)) =
        ApprovalRequest.create(UUID.randomUUID(), "plan.publish", "plan", "p1", null, "alice", "publicar plan anual 2027", ttl, now)

    @Test fun `requester cannot approve their own request`() {
        assertThrows(ForbiddenOperationException::class.java) { request().decide(true, "alice", null, now) }
    }

    @Test fun `a different person approves and it becomes consumable exactly once`() {
        val approved = request().decide(true, "bob", "ok", now)
        assertEquals(ApprovalStatus.APPROVED, approved.status)
        val consumed = approved.consume("plan.publish", "plan", "p1", "alice", now.plusSeconds(5))
        assertEquals(ApprovalStatus.CONSUMED, consumed.status)
        assertThrows(ConflictException::class.java) { consumed.consume("plan.publish", "plan", "p1", "alice", now.plusSeconds(6)) }
    }

    @Test fun `approval is bound to action target and requester`() {
        val approved = request().decide(true, "bob", null, now)
        assertThrows(ConflictException::class.java) { approved.consume("plan.retire", "plan", "p1", "alice", now) }
        assertThrows(ConflictException::class.java) { approved.consume("plan.publish", "plan", "p2", "alice", now) }
        assertThrows(ConflictException::class.java) { approved.consume("plan.publish", "plan", "p1", "mallory", now) }
    }

    @Test fun `expired request cannot be decided or consumed`() {
        assertThrows(ConflictException::class.java) { request().decide(true, "bob", null, now.plusSeconds(3600)) }
        val approved = request().decide(true, "bob", null, now)
        assertThrows(ConflictException::class.java) { approved.consume("plan.publish", "plan", "p1", "alice", now.plusSeconds(3600)) }
    }

    @Test fun `short reasons and absurd ttl are rejected`() {
        assertThrows(InvalidInputException::class.java) {
            ApprovalRequest.create(UUID.randomUUID(), "x.y.z", "t", "1", null, "a", "corto", null, now)
        }
        assertThrows(InvalidInputException::class.java) { request(Duration.ofDays(2)) }
    }

    @Test fun `only the requester can cancel`() {
        assertThrows(ForbiddenOperationException::class.java) { request().cancel("bob", now) }
        assertEquals(ApprovalStatus.CANCELED, request().cancel("alice", now).status)
    }
}
