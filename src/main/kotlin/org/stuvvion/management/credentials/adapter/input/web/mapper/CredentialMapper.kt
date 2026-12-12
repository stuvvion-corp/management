package org.stuvvion.management.credentials.adapter.input.web.mapper

import org.stuvvion.management.credentials.adapter.input.web.dto.response.CredentialChangePageResponse
import org.stuvvion.management.credentials.adapter.input.web.dto.response.CredentialChangeResponse
import org.stuvvion.management.credentials.adapter.input.web.dto.response.CredentialResponse
import org.stuvvion.management.credentials.application.result.CredentialChangePage
import org.stuvvion.management.credentials.application.result.CredentialView
import org.stuvvion.management.credentials.domain.model.CredentialChangeAction
import org.stuvvion.management.credentials.domain.service.CredentialMasking
import org.stuvvion.management.shared.adapter.input.web.CursorCodec

object CredentialMapper {
    fun toResponse(v: CredentialView) = CredentialResponse(
        key = v.definition.key, integration = v.definition.integration, label = v.definition.label, description = v.definition.description,
        secret = v.definition.secret, source = v.source.name, configured = v.configured,
        value = if (v.definition.secret) null else v.value, masked = v.masked,
        envVar = v.definition.envVar, allowedValues = v.definition.allowedValues,
        version = v.version, updatedBy = v.updatedBy, updatedAt = v.updatedAt,
    )

    fun toResponse(p: CredentialChangePage) = CredentialChangePageResponse(
        p.items.map {
            CredentialChangeResponse(
                it.id, it.key, it.action.name, it.version, it.actorId, it.reason,
                masked = if (it.valuePreview == null && it.action == CredentialChangeAction.SET) CredentialMasking.masked(it.hint) else null,
                value = it.valuePreview, correlationId = it.correlationId, occurredAt = it.occurredAt,
            )
        },
        p.next?.let { CursorCodec.encode(it.occurredAt, it.id) },
    )
}
