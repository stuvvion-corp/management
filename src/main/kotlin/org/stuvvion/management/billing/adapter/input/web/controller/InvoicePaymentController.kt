package org.stuvvion.management.billing.adapter.input.web.controller

import jakarta.validation.Valid
import java.util.UUID
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.billing.adapter.input.web.dto.request.InvoiceCardPaymentRequest
import org.stuvvion.management.billing.adapter.input.web.dto.request.InvoiceCheckoutRequest
import org.stuvvion.management.billing.adapter.input.web.dto.request.InvoiceModalCheckoutRequest
import org.stuvvion.management.billing.adapter.input.web.dto.response.InvoiceCheckoutResponse
import org.stuvvion.management.billing.application.port.input.PayInvoiceOnline
import org.stuvvion.management.billing.domain.model.BillingCaller
import org.stuvvion.management.shared.adapter.input.web.TokenClaims

/** Pago en línea de una factura por el propio tenant (la organización sale del token, y debe coincidir con la de la URL). */
@RestController
class InvoicePaymentController(private val pay: PayInvoiceOnline) {
    @PostMapping("/api/v1/organizations/{id}/invoices/{invoiceId}/checkout")
    suspend fun checkout(
        @AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @PathVariable invoiceId: UUID,
        @Valid @RequestBody(required = false) body: InvoiceCheckoutRequest?,
    ): InvoiceCheckoutResponse {
        val c = pay.checkout(BillingCaller.Tenant(TokenClaims.organizationId(jwt)), id, invoiceId, body?.payerEmail)
        return InvoiceCheckoutResponse(c.paymentId, c.provider, c.checkoutUrl)
    }

    /** Pago único en el modal de Nuvei. El resultado se confirma en `/payments/{paymentId}/confirm` o por webhook. */
    @PostMapping("/api/v1/organizations/{id}/invoices/{invoiceId}/checkout-modal")
    suspend fun checkoutModal(
        @AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @PathVariable invoiceId: UUID, @Valid @RequestBody body: InvoiceModalCheckoutRequest,
    ): org.stuvvion.management.payments.api.model.EmbeddedCheckout =
        pay.embeddedCheckout(BillingCaller.Tenant(TokenClaims.organizationId(jwt)), id, invoiceId, body.payerEmail)

    /** Cobro directo con tarjeta tokenizada. `status`: SUCCEEDED | DECLINED (reintentar con otra tarjeta) | PENDING (lo resuelve el webhook). */
    @PostMapping("/api/v1/organizations/{id}/invoices/{invoiceId}/pay-card")
    suspend fun payCard(
        @AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @PathVariable invoiceId: UUID, @Valid @RequestBody body: InvoiceCardPaymentRequest,
    ): org.stuvvion.management.payments.api.model.CardPaymentResult {
        val org = TokenClaims.organizationId(jwt)
        return pay.payWithCard(BillingCaller.Tenant(org), id, invoiceId, body.cardToken, org.toString(), body.payerEmail)
    }
}
