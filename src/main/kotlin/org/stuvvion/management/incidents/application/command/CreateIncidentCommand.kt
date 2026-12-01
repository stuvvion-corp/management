package org.stuvvion.management.incidents.application.command

import java.util.UUID
import org.stuvvion.management.incidents.domain.model.Severity

data class CreateIncidentCommand(
    val title: String,
    val description: String?,
    val severity: Severity,
    val appKey: String?,
    val organizationId: UUID?,
)
