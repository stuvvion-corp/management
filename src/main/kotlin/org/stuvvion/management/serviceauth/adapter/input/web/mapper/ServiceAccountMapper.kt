package org.stuvvion.management.serviceauth.adapter.input.web.mapper

import org.stuvvion.management.serviceauth.adapter.input.web.dto.response.ServiceAccountResponse
import org.stuvvion.management.serviceauth.adapter.input.web.dto.response.ServiceAccountSecretResponse
import org.stuvvion.management.serviceauth.application.result.CreatedServiceAccount
import org.stuvvion.management.serviceauth.domain.model.ServiceAccount

object ServiceAccountMapper {
    fun toResponse(a: ServiceAccount) = ServiceAccountResponse(
        a.clientId, a.description, a.scopes.sorted(), a.appKey, a.enabled, a.lastUsedAt?.toString(), a.rotatedAt?.toString(), a.createdAt.toString(),
    )

    fun toResponse(c: CreatedServiceAccount) = ServiceAccountSecretResponse(c.clientId, c.clientSecret, c.scopes.sorted())
}
