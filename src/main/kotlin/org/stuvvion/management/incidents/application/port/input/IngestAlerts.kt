package org.stuvvion.management.incidents.application.port.input

import org.stuvvion.management.incidents.application.command.AlertCommand
import org.stuvvion.management.incidents.application.result.AlertIngestResult
import org.stuvvion.management.shared.domain.model.Actor

interface IngestAlerts {
    suspend fun ingest(alerts: List<AlertCommand>, actor: Actor, correlationId: String?): AlertIngestResult
}
