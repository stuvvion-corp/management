package org.stuvvion.management.entitlements.adapter.input.web.controller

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
import org.stuvvion.management.entitlements.adapter.input.web.dto.request.AssignSubscriptionRequest
import org.stuvvion.management.entitlements.adapter.input.web.dto.request.ChangePlanRequest
import org.stuvvion.management.entitlements.adapter.input.web.dto.request.SubscriptionActionRequest
import org.stuvvion.management.entitlements.adapter.input.web.dto.request.SuspendRequest
import org.stuvvion.management.entitlements.adapter.input.web.dto.response.SubscriptionPageResponse
import org.stuvvion.management.entitlements.adapter.input.web.dto.response.SubscriptionResponse
import org.stuvvion.management.entitlements.adapter.input.web.mapper.toResponse
import org.stuvvion.management.entitlements.application.command.AssignSubscriptionCommand
import org.stuvvion.management.entitlements.application.command.ChangePlanCommand
import org.stuvvion.management.entitlements.application.port.input.AssignSubscription
import org.stuvvion.management.entitlements.application.port.input.ChangeSubscriptionPlan
import org.stuvvion.management.entitlements.application.port.input.ListSubscriptions
import org.stuvvion.management.entitlements.application.port.input.ReactivateSubscription
import org.stuvvion.management.entitlements.application.port.input.ScheduleCancellation
import org.stuvvion.management.entitlements.application.port.input.SuspendSubscription
import org.stuvvion.management.entitlements.application.query.SubscriptionCursor
import org.stuvvion.management.shared.adapter.input.web.CursorCodec
import org.stuvvion.management.shared.adapter.input.web.RequestContext

@RestController
@RequestMapping("/api/v1/platform/organizations/{organizationId}/subscriptions")
class SubscriptionController(
    private val assignUc: AssignSubscription,
    private val changeUc: ChangeSubscriptionPlan,
    private val cancelUc: ScheduleCancellation,
    private val suspendUc: SuspendSubscription,
    private val reactivateUc: ReactivateSubscription,
    private val listUc: ListSubscriptions,
) {
    @GetMapping
    suspend fun list(
        @PathVariable organizationId: UUID,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "50") limit: Int,
    ): SubscriptionPageResponse {
        val decoded = cursor?.let { CursorCodec.decode(it) }?.let { SubscriptionCursor(it.first, it.second) }
        val page = listUc.list(organizationId, decoded, limit)
        return SubscriptionPageResponse(page.items.map { it.toResponse() }, page.next?.let { CursorCodec.encode(it.createdAt, it.id) })
    }

    @PostMapping
    suspend fun assign(
        @PathVariable organizationId: UUID,
        @Valid @RequestBody body: AssignSubscriptionRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): ResponseEntity<SubscriptionResponse> {
        val saved = assignUc.assign(
            organizationId, AssignSubscriptionCommand(body.planVersionId!!, body.trialDays!!),
            RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
        )
        return ResponseEntity.created(URI.create("/api/v1/platform/organizations/$organizationId/subscriptions/${saved.id}"))
            .body(saved.toResponse())
    }

    @PostMapping("/{subscriptionId}/change-plan")
    suspend fun changePlan(
        @PathVariable organizationId: UUID,
        @PathVariable subscriptionId: UUID,
        @Valid @RequestBody body: ChangePlanRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): SubscriptionResponse = changeUc.change(
        organizationId, subscriptionId, ChangePlanCommand(body.planVersionId!!, body.timing!!, body.expectedVersion!!),
        RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
    ).toResponse()

    @PostMapping("/{subscriptionId}/cancel")
    suspend fun scheduleCancellation(
        @PathVariable organizationId: UUID,
        @PathVariable subscriptionId: UUID,
        @Valid @RequestBody body: SubscriptionActionRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): SubscriptionResponse = cancelUc.scheduleCancellation(
        organizationId, subscriptionId, body.expectedVersion!!, RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
    ).toResponse()

    @PostMapping("/{subscriptionId}/suspend")
    suspend fun suspendSubscription(
        @PathVariable organizationId: UUID,
        @PathVariable subscriptionId: UUID,
        @Valid @RequestBody body: SuspendRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): SubscriptionResponse = suspendUc.suspendSubscription(
        organizationId, subscriptionId, body.reason, body.expectedVersion!!,
        RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
    ).toResponse()

    @PostMapping("/{subscriptionId}/reactivate")
    suspend fun reactivate(
        @PathVariable organizationId: UUID,
        @PathVariable subscriptionId: UUID,
        @Valid @RequestBody body: SubscriptionActionRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): SubscriptionResponse = reactivateUc.reactivate(
        organizationId, subscriptionId, body.expectedVersion!!, RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
    ).toResponse()

    @PostMapping("/{subscriptionId}/activate")
    suspend fun activate(
        @PathVariable organizationId: UUID,
        @PathVariable subscriptionId: UUID,
        @Valid @RequestBody body: SubscriptionActionRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): SubscriptionResponse = reactivateUc.activate(
        organizationId, subscriptionId, body.expectedVersion!!, RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
    ).toResponse()
}
