package org.stuvvion.management.billing.adapter.input.web.controller

import java.util.UUID
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.billing.application.port.input.StartFirstPayment
import org.stuvvion.management.shared.adapter.input.web.TokenClaims
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType

data class FirstPaymentInvoiceResponse(val invoiceId: UUID, val totalMinor: Long, val currency: String, val period: String)

/** El cliente que contrató un plan de pago sin prueba obtiene aquí la factura de su primera cuota y la paga con `pay-card`. */
@RestController
class FirstPaymentController(private val first: StartFirstPayment) {
    @PostMapping("/api/v1/organizations/{id}/apps/{appKey}/first-payment-invoice")
    suspend fun invoice(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @PathVariable appKey: String): FirstPaymentInvoiceResponse {
        val org = TokenClaims.organizationId(jwt)
        if (org != id) throw NotFoundException("subscription") // no revela organizaciones ajenas
        val inv = first.invoiceFor(org, appKey, Actor("tenant:$org", ActorType.PLATFORM_USER), null)
        return FirstPaymentInvoiceResponse(inv.id, inv.totalMinor, inv.currency, inv.period)
    }
}
