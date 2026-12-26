package org.stuvvion.management.serviceauth.adapter.input.web.controller

import org.stuvvion.management.serviceauth.adapter.input.web.dto.request.UpdateServiceAccountRequest
import org.springframework.web.bind.annotation.PutMapping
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
import org.springframework.web.server.ResponseStatusException
import org.stuvvion.management.serviceauth.adapter.input.web.dto.request.CreateServiceAccountRequest
import org.stuvvion.management.serviceauth.adapter.input.web.dto.request.RotateServiceAccountRequest
import org.stuvvion.management.serviceauth.adapter.input.web.dto.response.ServiceAccountResponse
import org.stuvvion.management.serviceauth.adapter.input.web.dto.response.ServiceAccountSecretResponse
import org.stuvvion.management.serviceauth.adapter.input.web.mapper.ServiceAccountMapper
import org.stuvvion.management.serviceauth.application.port.input.ManageServiceAccounts
import org.stuvvion.management.shared.adapter.input.web.RequestContext

/** Administration of first-party service accounts. Requires scope `users:security` (platform-admin). Secrets are shown once. */
@RestController
@RequestMapping("/api/v1/platform/service-accounts")
class ServiceAccountsController(private val accounts: ManageServiceAccounts) {

    @GetMapping
    suspend fun list(): List<ServiceAccountResponse> = accounts.list().map(ServiceAccountMapper::toResponse)

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun create(@AuthenticationPrincipal jwt: Jwt, @Valid @RequestBody body: CreateServiceAccountRequest): ServiceAccountSecretResponse =
        try {
            ServiceAccountMapper.toResponse(accounts.create(RequestContext.actor(jwt).id, body.clientId, body.description, body.scopes, body.appKey))
        } catch (e: IllegalArgumentException) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, e.message)
        }

    @PutMapping("/{clientId}")
    suspend fun update(@AuthenticationPrincipal jwt: Jwt, @PathVariable clientId: String, @Valid @RequestBody body: UpdateServiceAccountRequest): ServiceAccountResponse =
        try {
            accounts.update(RequestContext.actor(jwt).id, clientId, body.description, body.scopes, body.appKey)
                ?.let(ServiceAccountMapper::toResponse) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "not found")
        } catch (e: IllegalArgumentException) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, e.message)
        }

    @PostMapping("/{clientId}/rotate")
    suspend fun rotate(@AuthenticationPrincipal jwt: Jwt, @PathVariable clientId: String, @Valid @RequestBody(required = false) body: RotateServiceAccountRequest?): ServiceAccountSecretResponse =
        ServiceAccountMapper.toResponse(
            accounts.rotate(RequestContext.actor(jwt).id, clientId, body?.graceSeconds ?: 3600) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "not found"),
        )

    @PostMapping("/{clientId}/disable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun disable(@AuthenticationPrincipal jwt: Jwt, @PathVariable clientId: String) {
        if (!accounts.setEnabled(RequestContext.actor(jwt).id, clientId, false)) throw ResponseStatusException(HttpStatus.NOT_FOUND, "not found")
    }

    @PostMapping("/{clientId}/enable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun enable(@AuthenticationPrincipal jwt: Jwt, @PathVariable clientId: String) {
        if (!accounts.setEnabled(RequestContext.actor(jwt).id, clientId, true)) throw ResponseStatusException(HttpStatus.NOT_FOUND, "not found")
    }
}
