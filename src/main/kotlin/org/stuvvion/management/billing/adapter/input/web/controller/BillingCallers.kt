package org.stuvvion.management.billing.adapter.input.web.controller

import org.springframework.security.oauth2.jwt.Jwt
import org.stuvvion.management.billing.domain.model.BillingCaller
import org.stuvvion.management.shared.adapter.input.web.RequestContext
import org.stuvvion.management.shared.adapter.input.web.TokenClaims
import org.stuvvion.management.shared.domain.model.ActorType

/** Quién lee facturación: el equipo de STUVVION o un miembro de la organización del token. */
internal fun billingReader(jwt: Jwt): BillingCaller = when {
    ("invoices:read:platform" in TokenClaims.scopes(jwt) || RequestContext.hasScope(jwt, "invoices:read:platform")) -> BillingCaller.Platform
    RequestContext.actor(jwt).type == ActorType.PLATFORM_USER -> BillingCaller.Tenant(TokenClaims.organizationId(jwt))
    else -> throw TokenClaims.forbidden()
}
