package org.stuvvion.management.impersonation.application.result

import org.stuvvion.management.impersonation.domain.model.ImpersonationSession

/** El token en claro se devuelve UNA sola vez; no es recuperable después. */
data class StartedImpersonation(val session: ImpersonationSession, val grantToken: String)
