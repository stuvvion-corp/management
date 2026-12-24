package org.stuvvion.management.billing.adapter.input.web.controller

import jakarta.validation.Valid
import java.util.UUID
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.util.UriComponentsBuilder
import org.stuvvion.management.billing.adapter.input.web.dto.request.EnrollAutoRenewalRequest
import org.stuvvion.management.billing.application.command.EnrollAutoRenewalCommand
import org.stuvvion.management.billing.application.port.input.ManageAutoRenewal
import org.stuvvion.management.billing.application.result.AutoRenewalView
import org.stuvvion.management.billing.application.result.RenewalOffer
import org.stuvvion.management.payments.api.model.CardPaymentResult
import org.stuvvion.management.payments.api.model.ThreeDsBrowser
import org.stuvvion.management.shared.adapter.input.web.RequestContext
import org.stuvvion.management.shared.adapter.input.web.TokenClaims
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType

/** Renovación automática de una suscripción con tarjeta: aceptación, estado y baja. */
@RestController
class AutoRenewalController(private val renewals: ManageAutoRenewal) {
    /** 404 si esa factura no permite activar la renovación automática. */
    @GetMapping("/api/v1/organizations/{id}/invoices/{invoiceId}/auto-renewal")
    suspend fun offer(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @PathVariable invoiceId: UUID): RenewalOffer = renewals.offer(own(jwt, id), invoiceId)

    /** Paga la factura con 3DS y activa la renovación. `status` como en `pay-card`, más AUTHENTICATION_REQUIRED (seguir en `/payments/{paymentId}/3ds`). */
    @PostMapping("/api/v1/organizations/{id}/invoices/{invoiceId}/auto-renewal")
    suspend fun enroll(
        @AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @PathVariable invoiceId: UUID, @Valid @RequestBody body: EnrollAutoRenewalRequest,
        exchange: ServerWebExchange,
    ): CardPaymentResult {
        val org = own(jwt, id)
        val headers = exchange.request.headers
        val browser = ThreeDsBrowser(
            termUrl = UriComponentsBuilder.fromUri(exchange.request.uri).replacePath("/api/v1/payments/nuvei/3ds-return").replaceQuery(null).build().toUriString(),
            ip = exchange.request.remoteAddress?.address?.hostAddress, language = body.browser.language, javaEnabled = body.browser.javaEnabled,
            colorDepth = body.browser.colorDepth, screenHeight = body.browser.screenHeight, screenWidth = body.browser.screenWidth,
            timezoneOffset = body.browser.timezoneOffset, userAgent = headers.getFirst("User-Agent").orEmpty().take(500),
            acceptHeader = headers.getFirst("Accept").orEmpty().take(500).ifBlank { "*/*" },
        )
        val command = EnrollAutoRenewalCommand(org, invoiceId, body.cardToken, body.cardBrand, body.cardLast4, body.cardExpiry, body.payerEmail,
            body.amountMinor, body.period, body.termsVersion, "tenant-user:${jwt.subject}", browser)
        return renewals.enroll(command, actor(jwt), correlation(exchange))
    }

    @GetMapping("/api/v1/organizations/{id}/apps/{appKey}/auto-renewal")
    suspend fun find(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @PathVariable appKey: String): AutoRenewalView = renewals.find(own(jwt, id), appKey)

    @PostMapping("/api/v1/organizations/{id}/apps/{appKey}/auto-renewal/cancel")
    suspend fun cancel(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @PathVariable appKey: String, exchange: ServerWebExchange): AutoRenewalView =
        renewals.cancel(own(jwt, id), appKey, actor(jwt), correlation(exchange))

    private fun own(jwt: Jwt, id: UUID): UUID = TokenClaims.organizationId(jwt).also { if (it != id) throw NotFoundException("invoice") } // no revela ajenos
    private fun actor(jwt: Jwt) = Actor("tenant-user:${jwt.subject}", ActorType.PLATFORM_USER)
    private fun correlation(exchange: ServerWebExchange) = RequestContext.correlationId(exchange.request.headers.getFirst("X-Correlation-Id"))
}
