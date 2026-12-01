package org.stuvvion.management.impersonation.adapter.input.web.controller

import jakarta.validation.Valid
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.impersonation.adapter.input.web.dto.request.ValidateImpersonationRequest
import org.stuvvion.management.impersonation.adapter.input.web.dto.response.ImpersonationValidationResponse
import org.stuvvion.management.impersonation.adapter.input.web.mapper.toResponse
import org.stuvvion.management.impersonation.application.port.input.ValidateImpersonation
import org.stuvvion.management.shared.adapter.input.web.TokenClaims

/** Lo llama la APLICACIÓN (token de servicio con `impersonation:validate`). La app validada sale del token, no del cuerpo. */
@RestController
@RequestMapping("/api/v1/impersonations")
class ImpersonationValidationController(private val validateImpersonation: ValidateImpersonation) {
    @PostMapping("/validate")
    suspend fun validate(
        @Valid @RequestBody body: ValidateImpersonationRequest,
        @AuthenticationPrincipal jwt: Jwt,
    ): ImpersonationValidationResponse = validateImpersonation.validate(body.token!!, TokenClaims.appKey(jwt)).toResponse()
}
