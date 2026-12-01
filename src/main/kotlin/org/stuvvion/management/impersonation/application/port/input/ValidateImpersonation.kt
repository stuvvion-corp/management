package org.stuvvion.management.impersonation.application.port.input

import org.stuvvion.management.impersonation.application.result.ImpersonationContext

interface ValidateImpersonation {
    /** Respuesta uniforme (NotFound) para token inexistente, vencido, terminado o de otra aplicación. */
    suspend fun validate(token: String, appKey: String): ImpersonationContext
}
