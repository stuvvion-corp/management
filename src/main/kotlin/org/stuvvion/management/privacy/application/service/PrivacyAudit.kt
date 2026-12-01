package org.stuvvion.management.privacy.application.service

import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.shared.domain.model.Actor

/** Auditoría de privacidad: nunca incluye datos personales del titular, solo ids y tipos. */
class PrivacyAudit(private val audit: AuditRecorder) {
    suspend fun record(actor: Actor, action: String, targetType: String, targetId: String, correlationId: String?, metadata: Map<String, String> = emptyMap()) =
        audit.record(AuditRecord(actor, action, targetType, targetId, null, AuditOutcome.SUCCESS, correlationId, metadata))
}
