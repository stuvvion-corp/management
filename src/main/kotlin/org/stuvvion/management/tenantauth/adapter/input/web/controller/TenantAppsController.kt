package org.stuvvion.management.tenantauth.adapter.input.web.controller

import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ServerWebExchange
import org.stuvvion.management.tenantauth.adapter.input.web.dto.request.LaunchRequest
import org.stuvvion.management.tenantauth.adapter.input.web.dto.request.TenantChangePlanRequest
import org.stuvvion.management.tenantauth.adapter.input.web.dto.request.SubscribeRequest
import org.stuvvion.management.tenantauth.adapter.input.web.dto.response.LaunchResponse
import org.stuvvion.management.tenantauth.adapter.input.web.dto.response.TenantAppResponse
import org.stuvvion.management.tenantauth.adapter.input.web.mapper.TenantAuthMapper
import org.stuvvion.management.tenantauth.application.port.input.TenantAppAccess

/** Cada app (StuvGraph, StuvCommerce…) se contrata y se abre por separado: una suscripción por (organización, app). */
@RestController
@RequestMapping("/api/v1/tenant/apps")
class TenantAppsController(private val apps: TenantAppAccess) {

    @GetMapping
    suspend fun list(@AuthenticationPrincipal jwt: Jwt): List<TenantAppResponse> =
        apps.apps(TenantAuthMapper.userId(jwt)).map(TenantAuthMapper::toResponse)

    @PostMapping("/{appKey}/subscribe")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun subscribe(@PathVariable appKey: String, @Valid @RequestBody body: SubscribeRequest, @AuthenticationPrincipal jwt: Jwt, exchange: ServerWebExchange): TenantAppResponse =
        TenantAuthMapper.toResponse(apps.subscribe(TenantAuthMapper.userId(jwt), appKey, body.planVersionId, TenantAuthMapper.client(exchange)))

    @PostMapping("/{appKey}/change-plan")
    suspend fun changePlan(@PathVariable appKey: String, @Valid @RequestBody body: TenantChangePlanRequest, @AuthenticationPrincipal jwt: Jwt, exchange: ServerWebExchange): TenantAppResponse =
        TenantAuthMapper.toResponse(apps.changePlan(TenantAuthMapper.userId(jwt), appKey, body.planVersionId, body.immediately, TenantAuthMapper.client(exchange)))

    @PostMapping("/{appKey}/launch")
    suspend fun launch(
        @PathVariable appKey: String, @Valid @RequestBody(required = false) body: LaunchRequest?, @AuthenticationPrincipal jwt: Jwt, exchange: ServerWebExchange,
    ): LaunchResponse =
        TenantAuthMapper.toResponse(apps.launch(TenantAuthMapper.userId(jwt), appKey, TenantAuthMapper.client(exchange), body?.state))
}
