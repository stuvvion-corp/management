package org.stuvvion.management.approvals.adapter.input.web.controller

import jakarta.validation.Valid
import java.net.URI
import java.util.UUID
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.approvals.adapter.input.web.dto.request.DecideApprovalRequest
import org.stuvvion.management.approvals.adapter.input.web.dto.request.RequestApprovalRequest
import org.stuvvion.management.approvals.adapter.input.web.dto.response.ApprovalPageResponse
import org.stuvvion.management.approvals.adapter.input.web.dto.response.ApprovalResponse
import org.stuvvion.management.approvals.adapter.input.web.mapper.toResponse
import org.stuvvion.management.approvals.application.command.RequestApprovalCommand
import org.stuvvion.management.approvals.application.port.input.CancelApproval
import org.stuvvion.management.approvals.application.port.input.DecideApproval
import org.stuvvion.management.approvals.application.port.input.GetApproval
import org.stuvvion.management.approvals.application.port.input.ListApprovals
import org.stuvvion.management.approvals.application.port.input.RequestApproval
import org.stuvvion.management.approvals.application.query.ApprovalCursor
import org.stuvvion.management.approvals.application.query.ListApprovalsQuery
import org.stuvvion.management.approvals.domain.model.ApprovalStatus
import org.stuvvion.management.shared.adapter.input.web.CursorCodec
import org.stuvvion.management.shared.adapter.input.web.RequestContext
import org.stuvvion.management.shared.domain.exception.ForbiddenOperationException
import org.stuvvion.management.shared.domain.service.PlatformRoleScopes

@RestController
@RequestMapping("/api/v1/platform/approvals")
class ApprovalController(
    private val requestApproval: RequestApproval,
    private val decideApproval: DecideApproval,
    private val cancelApproval: CancelApproval,
    private val getApproval: GetApproval,
    private val listApprovals: ListApprovals,
) {
    @PostMapping
    suspend fun request(
        @Valid @RequestBody body: RequestApprovalRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): ResponseEntity<ApprovalResponse> {
        val selfApprove = body.selfApprove == true
        if (selfApprove && !RequestContext.hasScope(jwt, PlatformRoleScopes.SELF_APPROVE_SCOPE)) throw ForbiddenOperationException("only a super admin can approve its own request")
        val created = requestApproval.request(
            RequestApprovalCommand(body.action!!, body.targetType!!, body.targetId!!, body.organizationId, body.reason!!, body.ttlMinutes, selfApprove),
            RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
        )
        return ResponseEntity.created(URI.create("/api/v1/platform/approvals/${created.id}")).body(created.toResponse())
    }

    @GetMapping("/{id}")
    suspend fun get(@PathVariable id: UUID): ApprovalResponse = getApproval.get(id).toResponse()

    @GetMapping
    suspend fun list(
        @RequestParam(required = false) status: ApprovalStatus?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "50") limit: Int,
    ): ApprovalPageResponse {
        val decoded = cursor?.let { CursorCodec.decode(it) }?.let { ApprovalCursor(it.first, it.second) }
        val page = listApprovals.list(ListApprovalsQuery(status, decoded, limit))
        return ApprovalPageResponse(page.items.map { it.toResponse() }, page.next?.let { CursorCodec.encode(it.createdAt, it.id) })
    }

    @PostMapping("/{id}/approve")
    suspend fun approve(
        @PathVariable id: UUID, @Valid @RequestBody body: DecideApprovalRequest, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): ApprovalResponse = decideApproval.decide(
        id, true, body.note, body.expectedVersion!!, RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
    ).toResponse()

    @PostMapping("/{id}/reject")
    suspend fun reject(
        @PathVariable id: UUID, @Valid @RequestBody body: DecideApprovalRequest, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): ApprovalResponse = decideApproval.decide(
        id, false, body.note, body.expectedVersion!!, RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
    ).toResponse()

    @PostMapping("/{id}/cancel")
    suspend fun cancel(
        @PathVariable id: UUID, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): ApprovalResponse = cancelApproval.cancel(id, RequestContext.actor(jwt), RequestContext.correlationId(correlationId)).toResponse()
}
