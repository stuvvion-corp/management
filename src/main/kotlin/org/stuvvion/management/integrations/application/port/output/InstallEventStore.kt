package org.stuvvion.management.integrations.application.port.output

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.integrations.domain.model.InstallEvent
import org.stuvvion.management.integrations.domain.model.InstallEventType

interface InstallEventStore {
    /** Registra el evento tomando organización, app e integración de la propia instalación (misma transacción que el cambio). */
    suspend fun append(id: UUID, installId: UUID, type: InstallEventType, now: Instant)
    suspend fun listForApp(appKey: String, after: java.time.Instant?, afterId: UUID?, limit: Int): List<InstallEvent>
}
