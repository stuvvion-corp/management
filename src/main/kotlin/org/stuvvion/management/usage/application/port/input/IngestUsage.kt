package org.stuvvion.management.usage.application.port.input

import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.usage.application.command.UsageEventCommand
import org.stuvvion.management.usage.application.result.IngestResult

interface IngestUsage {
    suspend fun ingest(callerAppKey: String, events: List<UsageEventCommand>, actor: Actor): IngestResult

}