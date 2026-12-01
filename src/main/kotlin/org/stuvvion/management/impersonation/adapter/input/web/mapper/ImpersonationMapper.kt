package org.stuvvion.management.impersonation.adapter.input.web.mapper

import org.stuvvion.management.impersonation.adapter.input.web.dto.response.ImpersonationSessionResponse
import org.stuvvion.management.impersonation.adapter.input.web.dto.response.ImpersonationValidationResponse
import org.stuvvion.management.impersonation.application.result.ImpersonationContext
import org.stuvvion.management.impersonation.domain.model.ImpersonationSession

fun ImpersonationSession.toResponse() = ImpersonationSessionResponse(
    id, actorId, targetUserId, organizationId, appKey, reason, status.name, startedAt, expiresAt, endedAt, endedBy,
)

fun ImpersonationContext.toResponse() = ImpersonationValidationResponse(
    sessionId, actorId, effectiveUserId, organizationId, appKey, expiresAt,
)
