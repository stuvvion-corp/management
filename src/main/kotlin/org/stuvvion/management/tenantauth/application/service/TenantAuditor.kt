package org.stuvvion.management.tenantauth.application.service

import java.util.UUID
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.tenantauth.application.command.TenantClientInfo
import org.stuvvion.management.tenantauth.domain.service.TenantOpaqueTokens

/**
 * Auditoría de la autenticación de clientes. Nunca registra contraseñas, tokens ni códigos; el correo solo como hash corto.
 * El actor se etiqueta `tenant-user:<id>` (el catálogo de tipos de actor de auditoría es cerrado: PLATFORM_USER|SERVICE|SYSTEM).
 */
class TenantAuditor(private val audit: AuditRecorder) {
    suspend fun record(
        userId: UUID?, organizationId: UUID?, action: String, outcome: AuditOutcome, client: TenantClientInfo?,
        metadata: Map<String, String> = emptyMap(),
    ) {
        val meta = buildMap {
            putAll(metadata)
            client?.ip?.let { put("ip", it.take(64)) }
            client?.userAgent?.let { put("userAgent", it.take(200)) }
        }
        val actor = Actor(userId?.let { "tenant-user:$it" } ?: "anonymous", ActorType.PLATFORM_USER)
        audit.record(AuditRecord(actor, action, "tenant_user", userId?.toString(), organizationId, outcome, client?.correlationId, meta))
    }

    fun emailTag(email: String): String = TenantOpaqueTokens.hash(email.trim().lowercase()).take(12)
}
