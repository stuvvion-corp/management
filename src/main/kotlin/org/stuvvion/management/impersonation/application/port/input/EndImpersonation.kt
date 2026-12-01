package org.stuvvion.management.impersonation.application.port.input

import java.util.UUID
import org.stuvvion.management.impersonation.domain.model.ImpersonationSession
import org.stuvvion.management.shared.domain.model.Actor

interface EndImpersonation {
    /** Finaliza la sesión. Un tercero solo puede hacerlo con `canRevokeOthers` (se registra como REVOKED). */
    suspend fun end(id: UUID, actor: Actor, canRevokeOthers: Boolean, correlationId: String?): ImpersonationSession
}
