package org.stuvvion.management.adminauth.application.service

import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.adminauth.application.command.ClientInfo
import org.stuvvion.management.adminauth.domain.service.OpaqueTokens

/** Auditoría de autenticación. Nunca registra contraseñas, tokens ni códigos; el correo solo como hash corto. */
class AuthAudit(private val audit: AuditRecorder) {
    suspend fun record(
        actorId: String?, action: String, targetId: String?, outcome: AuditOutcome, client: ClientInfo?,
        metadata: Map<String, String> = emptyMap(),
    ) {
        val meta = buildMap {
            putAll(metadata)
            client?.ip?.let { put("ip", it.take(64)) }
            client?.userAgent?.let { put("userAgent", it.take(200)) }
        }
        audit.record(AuditRecord(Actor(actorId ?: "anonymous", ActorType.PLATFORM_USER), action, "admin", targetId, null, outcome, client?.correlationId, meta))
    }

    fun emailTag(email: String): String = OpaqueTokens.hash(email.trim().lowercase()).take(12)
}
