package org.stuvvion.management.credentials.adapter.input.web.controller

import jakarta.validation.Valid
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.credentials.adapter.input.web.dto.request.ClearCredentialRequest
import org.stuvvion.management.credentials.adapter.input.web.dto.request.SetCredentialRequest
import org.stuvvion.management.credentials.adapter.input.web.dto.response.CredentialChangePageResponse
import org.stuvvion.management.credentials.adapter.input.web.dto.response.CredentialResponse
import org.stuvvion.management.credentials.adapter.input.web.mapper.CredentialMapper
import org.stuvvion.management.credentials.application.port.input.ManageCredentials
import org.stuvvion.management.credentials.application.result.CredentialChangePage
import org.stuvvion.management.shared.adapter.input.web.CursorCodec
import org.stuvvion.management.shared.adapter.input.web.RequestContext

/**
 * Credentials area of Manager (platform administrators only). Reading requires `credentials:read`; saving or reverting to the
 * `.env` value requires `credentials:write` (super admin). Secret values are write-only: responses carry them masked.
 */
@RestController
@RequestMapping("/api/v1/platform/credentials")
class CredentialsController(private val credentials: ManageCredentials) {

    @GetMapping
    suspend fun list(): List<CredentialResponse> = credentials.list().map(CredentialMapper::toResponse)

    @GetMapping("/changes")
    suspend fun changes(
        @RequestParam(required = false) key: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "50") limit: Int,
    ): CredentialChangePageResponse {
        val decoded = cursor?.let { CursorCodec.decode(it) }?.let { CredentialChangePage.Cursor(it.first, it.second) }
        return CredentialMapper.toResponse(credentials.history(key?.takeIf { it.isNotBlank() }, decoded, limit))
    }

    @PutMapping("/{key}")
    suspend fun set(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable key: String,
        @Valid @RequestBody body: SetCredentialRequest,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): CredentialResponse = CredentialMapper.toResponse(
        credentials.set(RequestContext.actor(jwt), key, body.value, body.reason, body.expectedVersion, RequestContext.correlationId(correlationId)),
    )

    @PostMapping("/{key}/clear")
    suspend fun clear(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable key: String,
        @Valid @RequestBody body: ClearCredentialRequest,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): CredentialResponse = CredentialMapper.toResponse(
        credentials.clear(RequestContext.actor(jwt), key, body.reason, body.expectedVersion, RequestContext.correlationId(correlationId)),
    )
}
