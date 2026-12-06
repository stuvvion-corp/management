package org.stuvvion.management.approvals.application.port.input

import org.stuvvion.management.approvals.application.command.RequestApprovalCommand
import org.stuvvion.management.approvals.domain.model.ApprovalRequest
import org.stuvvion.management.shared.domain.model.Actor

interface RequestApproval {
    suspend fun request(command: RequestApprovalCommand, actor: Actor, correlationId: String?): ApprovalRequest // command.selfApprove is honoured only after the controller verified the super-admin scope
}
