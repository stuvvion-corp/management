package org.stuvvion.management.payments.adapter.input.web.controller

import jakarta.validation.Valid
import java.util.UUID
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.payments.adapter.input.web.dto.request.ConfirmPaymentRequest
import org.stuvvion.management.payments.adapter.input.web.dto.request.ContinueAuthenticationRequest
import org.stuvvion.management.payments.api.model.CardPaymentResult
import org.stuvvion.management.payments.application.port.input.CompletePayment
import org.stuvvion.management.shared.adapter.input.web.TokenClaims
import org.stuvvion.management.shared.domain.exception.NotFoundException

/** Pasos que el cliente termina en su navegador: resultado del modal de Nuvei y autenticación 3DS. */
@RestController
class CustomerPaymentController(private val complete: CompletePayment) {
    @PostMapping("/api/v1/organizations/{id}/payments/{paymentId}/confirm")
    suspend fun confirm(
        @AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @PathVariable paymentId: UUID, @Valid @RequestBody body: ConfirmPaymentRequest,
    ): CardPaymentResult = complete.confirmEmbedded(own(jwt, id), paymentId, body.transactionId)

    @PostMapping("/api/v1/organizations/{id}/payments/{paymentId}/3ds")
    suspend fun authenticate(
        @AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @PathVariable paymentId: UUID, @Valid @RequestBody body: ContinueAuthenticationRequest,
    ): CardPaymentResult = complete.continueAuthentication(own(jwt, id), paymentId, body.step, body.cres)

    private fun own(jwt: Jwt, id: UUID): UUID = TokenClaims.organizationId(jwt).also { if (it != id) throw NotFoundException("payment") } // no revela ajenos
}
