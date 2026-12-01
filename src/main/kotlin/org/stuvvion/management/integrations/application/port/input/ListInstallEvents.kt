package org.stuvvion.management.integrations.application.port.input

import org.stuvvion.management.integrations.application.query.InstallEventCursor
import org.stuvvion.management.integrations.application.result.InstallEventPage

interface ListInstallEvents {
    /** Eventos de UNA aplicación en orden cronológico, a partir de un cursor (lectura incremental). */
    suspend fun list(appKey: String, after: InstallEventCursor?, limit: Int): InstallEventPage
}
