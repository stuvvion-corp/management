package org.stuvvion.management.plans.adapter.input.web.controller

import java.util.UUID
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.plans.adapter.input.web.dto.response.PublishedPlanPageResponse
import org.stuvvion.management.plans.adapter.input.web.dto.response.PublishedPlanResponse
import org.stuvvion.management.plans.adapter.input.web.mapper.toResponse
import org.stuvvion.management.plans.application.port.input.TenantPlanQueries
import org.stuvvion.management.plans.application.query.PlanCursor
import org.stuvvion.management.shared.adapter.input.web.CursorCodec
import org.stuvvion.management.shared.adapter.input.web.TokenClaims

@RestController
@RequestMapping("/api/v1/plans")
class TenantPlanController(private val queries: TenantPlanQueries) {

    @GetMapping
    suspend fun list(
        @RequestParam app: String,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "50") limit: Int,
        @AuthenticationPrincipal jwt: Jwt,
    ): PublishedPlanPageResponse {
        val decoded = cursor?.let { CursorCodec.decode(it) }?.let { PlanCursor(it.first, it.second) }
        val page = queries.list(TokenClaims.organizationId(jwt), app, decoded, limit)
        return PublishedPlanPageResponse(page.items.map { it.toResponse() }, page.next?.let { CursorCodec.encode(it.createdAt, it.id) })
    }

    @GetMapping("/{planId}")
    suspend fun get(@PathVariable planId: UUID, @AuthenticationPrincipal jwt: Jwt): PublishedPlanResponse =
        queries.get(TokenClaims.organizationId(jwt), planId).let { it.summary.toResponse(it.grants) }
}