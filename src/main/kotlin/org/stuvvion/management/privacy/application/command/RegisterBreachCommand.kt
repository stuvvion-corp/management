package org.stuvvion.management.privacy.application.command

import java.time.Instant
import org.stuvvion.management.privacy.domain.model.BreachSeverity

data class RegisterBreachCommand(
    val title: String, val description: String, val severity: BreachSeverity, val detectedAt: Instant?,
    val dataCategories: List<String>, val affectedSubjectsEstimate: Int?,
)
