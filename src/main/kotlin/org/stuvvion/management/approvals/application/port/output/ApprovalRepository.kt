package org.stuvvion.management.approvals.application.port.output

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.approvals.domain.model.ApprovalRequest

interface ApprovalRepository {
    suspend fun insert(approval: ApprovalRequest): ApprovalRequest
    suspend fun findById(id: UUID): ApprovalRequest?
    /** Persiste el nuevo estado con control optimista; null si la versión cambió. */
    suspend fun update(approval: ApprovalRequest, expectedVersion: Long): ApprovalRequest?
    suspend fun expire(now: Instant): Long
}
