package org.stuvvion.management.plans.adapter.input.web.controller

import jakarta.validation.Valid
import java.net.URI
import java.util.UUID
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.plans.adapter.input.web.dto.request.CreatePlanRequest
import org.stuvvion.management.plans.adapter.input.web.dto.request.UpdateVersionRequest
import org.stuvvion.management.plans.adapter.input.web.dto.request.VersionActionRequest
import org.stuvvion.management.plans.adapter.input.web.dto.request.VersionContentRequest
import org.stuvvion.management.plans.adapter.input.web.dto.response.PlanDetailResponse
import org.stuvvion.management.plans.adapter.input.web.dto.response.PlanPageResponse
import org.stuvvion.management.plans.adapter.input.web.dto.response.PlanResponse
import org.stuvvion.management.plans.adapter.input.web.dto.response.PlanVersionResponse
import org.stuvvion.management.plans.adapter.input.web.mapper.toResponse
import org.stuvvion.management.plans.application.command.CreatePlanCommand
import org.stuvvion.management.plans.application.port.input.CreatePlan
import org.stuvvion.management.plans.application.port.input.CreatePlanVersion
import org.stuvvion.management.plans.application.port.input.PlatformPlanQueries
import org.stuvvion.management.plans.application.port.input.PublishPlanVersion
import org.stuvvion.management.plans.application.port.input.RetirePlanVersion
import org.stuvvion.management.plans.application.port.input.UpdateDraftVersion
import org.stuvvion.management.plans.application.query.ListPlansQuery
import org.stuvvion.management.plans.application.query.PlanCursor
import org.stuvvion.management.shared.adapter.input.web.CursorCodec
import org.stuvvion.management.shared.adapter.input.web.RequestContext

@RestController
@RequestMapping("/api/v1/platform/plans")
class PlatformPlanController(
    private val createPlan: CreatePlan,
    private val createVersion: CreatePlanVersion,
    private val updateDraft: UpdateDraftVersion,
    private val publishVersion: PublishPlanVersion,
    private val retireVersion: RetirePlanVersion,
    private val queries: PlatformPlanQueries,
) {
    @PostMapping
    suspend fun create(
        @Valid @RequestBody body: CreatePlanRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): ResponseEntity<PlanResponse> {
        val plan = createPlan.create(
            CreatePlanCommand(body.appKey, body.planKey, body.name, body.visibility!!, body.organizationId),
            RequestContext.actor(jwt),
            RequestContext.correlationId(correlationId),
        )
        return ResponseEntity.created(URI.create("/api/v1/platform/plans/${plan.id}")).body(plan.toResponse())
    }

    @GetMapping
    suspend fun list(
        @RequestParam(required = false) app: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "50") limit: Int,
    ): PlanPageResponse {
        val decoded = cursor?.let { CursorCodec.decode(it) }?.let { PlanCursor(it.first, it.second) }
        val page = queries.list(ListPlansQuery(app, decoded, limit))
        return PlanPageResponse(page.items.map { it.toResponse() }, page.next?.let { CursorCodec.encode(it.createdAt, it.id) })
    }

    @GetMapping("/{planId}")
    suspend fun detail(@PathVariable planId: UUID): PlanDetailResponse =
        queries.detail(planId).let { PlanDetailResponse(it.plan.toResponse(), it.versions.map { v -> v.toResponse() }) }

    @PostMapping("/{planId}/versions")
    suspend fun createVersion(
        @PathVariable planId: UUID,
        @Valid @RequestBody body: VersionContentRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): ResponseEntity<PlanVersionResponse> {
        val version = createVersion.create(planId, body.toCommand(), RequestContext.actor(jwt), RequestContext.correlationId(correlationId))
        return ResponseEntity.created(URI.create("/api/v1/platform/plans/$planId/versions/${version.id}")).body(version.toResponse())
    }

    @GetMapping("/{planId}/versions/{versionId}")
    suspend fun version(@PathVariable planId: UUID, @PathVariable versionId: UUID): PlanVersionResponse =
        queries.version(planId, versionId).toResponse()

    @PatchMapping("/{planId}/versions/{versionId}")
    suspend fun updateDraft(
        @PathVariable planId: UUID,
        @PathVariable versionId: UUID,
        @Valid @RequestBody body: UpdateVersionRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): PlanVersionResponse =
        updateDraft.update(
            planId, versionId, body.content!!.toCommand(), body.expectedVersion!!,
            RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
        ).toResponse()

    @PostMapping("/{planId}/versions/{versionId}/publish")
    suspend fun publish(
        @PathVariable planId: UUID,
        @PathVariable versionId: UUID,
        @Valid @RequestBody body: VersionActionRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): PlanVersionResponse =
        publishVersion.publish(
            planId, versionId, body.expectedVersion!!, RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
            RequestContext.hasScope(jwt, org.stuvvion.management.shared.domain.service.PlatformRoleScopes.SELF_APPROVE_SCOPE),
        ).toResponse()

    @PostMapping("/{planId}/versions/{versionId}/retire")
    suspend fun retire(
        @PathVariable planId: UUID,
        @PathVariable versionId: UUID,
        @Valid @RequestBody body: VersionActionRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): PlanVersionResponse =
        retireVersion.retire(
            planId, versionId, body.expectedVersion!!, RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
        ).toResponse()
}